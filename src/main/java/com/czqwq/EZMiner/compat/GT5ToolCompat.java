package com.czqwq.EZMiner.compat;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.czqwq.EZMiner.utils.SafeReflection;
import com.czqwq.EZMiner.utils.ToolHarvestEligibility;

/**
 * Reflection bridge for GregTech 5 Unofficial tool compatibility.
 * <p>
 * All GT5 classes are accessed purely through reflection so EZMiner has zero
 * compile-time dependency on GT5. When GT5 is not installed every public method
 * returns a safe default ({@code false}, {@code -1}, or {@code 0F}).
 * <p>
 * This class lives in the {@code compat} package alongside other optional-mod
 * bridges and is explicitly initialised from {@code ClientProxy} so that
 * feature handlers stay decoupled from compatibility concerns.
 */
public class GT5ToolCompat {

    /** Guards the resolution block so a racing caller never observes a half-initialised bridge. */
    private static final Object INIT_LOCK = new Object();

    private static volatile boolean initialized;
    private static boolean gtLoaded;
    /**
     * Whether the GT <em>toolbox</em> subsystem resolved. The toolbox classes
     * ({@code ItemGTToolbox}, {@code ToolboxItemStackHandler}, {@code PickResults},
     * …) only exist on newer GT5U — GT5U 5.09.51.482 does not ship them. When
     * {@code false}, the core tool features stay enabled and every toolbox method
     * returns a safe default ({@code false}/{@code -1}).
     */
    private static boolean toolboxLoaded;

    // ── Cached classes ───────────────────────────────────────────────────────
    private static Class<?> classMetaGeneratedTool;
    private static Class<?> classItemGTToolbox;
    private static Class<?> classIToolStats;
    private static Class<?> classToolboxPickBlockDecider;
    private static Class<?> classToolboxItemStackHandler;
    private static Class<?> classPickResults;

    // ── Cached MetaGeneratedTool methods ─────────────────────────────────────
    private static Method mGetToolStats;
    private static Method mGetToolCombatDamage;

    // ── Cached IToolStats methods ────────────────────────────────────────────
    private static Method mIsMinableBlock;
    private static Method mGetBaseQuality;

    // ── Cached toolbox methods ───────────────────────────────────────────────
    private static Method mGetSuggestedTool;
    private static Method mPickResultsSuggestedTools;
    private static Method mPickResultsForceDeselect;
    private static Method mToolboxItemStackHandlerGetStackInSlot;
    private static Method mToolboxItemStackHandlerGetSlots;
    /** {@code ItemGTToolbox.sendChangeToolPacket(int, int)} — private static. */
    private static Method mSendChangeToolPacket;
    /** Cached {@code ToolboxSlot.getSlotID()} — resolved lazily with the slot layout. */
    private static Method mToolboxSlotGetSlotID;
    /** Slot IDs of GT's activatable tool slots ({@code ToolboxSlot.TOOL_SLOTS}); empty until resolved. */
    private static int[] selectableToolboxSlotIds = new int[0];
    /** {@link #selectableToolboxSlotIds} as a slot-id lookup table. */
    private static boolean[] selectableToolboxSlotMap = new boolean[0];
    /** Lazy {@code ToolboxSlot} layout resolution state. */
    private static volatile boolean toolboxSlotLayoutResolved;
    private static boolean toolboxSlotLayoutAvailable;
    /** Cached {@code ItemGTToolbox.CURRENT_TOOL_KEY}; resolved lazily on the first repair scan. */
    private static String mCurrentToolKey;
    private static boolean currentToolKeyResolved;

    // ── Sword / Tool attack damage fields (MCP first, SRG fallback) ──────────
    private static final String[] SWORD_DAMAGE_FIELDS = { "field_150934_a", "weaponDamage" };
    private static final String[] TOOL_DAMAGE_FIELDS = { "damageVsEntity", "field_78036_m" };

    // ── Initialisation ───────────────────────────────────────────────────────

    /**
     * Safe to call from either side; idempotent and thread-safe.
     *
     * <p>
     * Must be called from {@code CommonProxy} (not only {@code ClientProxy}): the bridge
     * feeds {@code ToolHarvestEligibility}, which runs on the <strong>server</strong>. With
     * only the client call, a dedicated server left {@code gtLoaded == false} forever and
     * fell through to {@code ForgeHooks.canToolHarvestBlock}, which wrongly accepts a GT
     * wrench for stone. The first call resolves the classes under {@link #INIT_LOCK} and
     * publishes {@code initialized} only after the resolution finished, so a second thread
     * can never observe {@code initialized == true} together with {@code gtLoaded == false}.
     * </p>
     */
    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            resolve();
            initialized = true;
        }
    }

    private static void resolve() {
        try {
            // Core GT classes: MetaGeneratedTool + IToolStats exist on every GT5U
            // generation (5.09.51.482 and master). The toolbox classes do NOT exist
            // on old GT5U, so they are resolved separately and treated as optional.
            classMetaGeneratedTool = SafeReflection.forName("gregtech.api.items.MetaGeneratedTool");
            classIToolStats = SafeReflection.forName("gregtech.api.interfaces.IToolStats");

            // The core bridge can only work when the two tool pillars resolve.
            if (classMetaGeneratedTool == null || classIToolStats == null) {
                gtLoaded = false;
                return;
            }

            mGetToolStats = SafeReflection.getMethod(classMetaGeneratedTool, "getToolStats", ItemStack.class);
            mGetToolCombatDamage = SafeReflection
                .getMethod(classMetaGeneratedTool, "getToolCombatDamage", ItemStack.class);
            mIsMinableBlock = SafeReflection.getMethod(classIToolStats, "isMinableBlock", Block.class, int.class);
            mGetBaseQuality = SafeReflection.getMethod(classIToolStats, "getBaseQuality");

            // All core methods must resolve for GT compat to be considered loaded.
            if (mGetToolStats == null || mGetToolCombatDamage == null
                || mIsMinableBlock == null
                || mGetBaseQuality == null) {
                gtLoaded = false;
                return;
            }

            // ── Toolbox subsystem (optional). On old GT5U these classes are absent;
            // the core bridge stays loaded and toolbox methods degrade gracefully. ──
            classItemGTToolbox = SafeReflection.forName("gregtech.common.items.ItemGTToolbox");
            classToolboxPickBlockDecider = SafeReflection
                .forName("gregtech.common.items.toolbox.ToolboxPickBlockDecider");
            classToolboxItemStackHandler = SafeReflection
                .forName("gregtech.common.items.toolbox.ToolboxItemStackHandler");
            classPickResults = SafeReflection.forName("gregtech.common.items.toolbox.pickblock.PickResults");

            if (classItemGTToolbox != null && classToolboxPickBlockDecider != null
                && classToolboxItemStackHandler != null
                && classPickResults != null) {
                mGetSuggestedTool = SafeReflection
                    .getMethod(classToolboxPickBlockDecider, "getSuggestedTool", EntityPlayer.class);

                // PickResults: find suggestedTools() and forceDeselect() by name + arity.
                for (Method m : classPickResults.getMethods()) {
                    if (m.getName()
                        .equals("suggestedTools") && m.getParameterTypes().length == 0) {
                        mPickResultsSuggestedTools = m;
                        mPickResultsSuggestedTools.setAccessible(true);
                    } else if (m.getName()
                        .equals("forceDeselect") && m.getParameterTypes().length == 0) {
                            mPickResultsForceDeselect = m;
                            mPickResultsForceDeselect.setAccessible(true);
                        }
                }
                // ToolboxItemStackHandler: find getStackInSlot(int) and getSlots()
                mToolboxItemStackHandlerGetStackInSlot = SafeReflection
                    .getMethod(classToolboxItemStackHandler, "getStackInSlot", int.class);
                mToolboxItemStackHandlerGetSlots = SafeReflection.getMethod(classToolboxItemStackHandler, "getSlots");
                // sendChangeToolPacket is private static
                mSendChangeToolPacket = SafeReflection
                    .getDeclaredMethod(classItemGTToolbox, "sendChangeToolPacket", int.class, int.class);

                // All toolbox methods must resolve for toolbox support to be considered
                // loaded; a partial toolbox init is worse than a clean "no toolbox".
                toolboxLoaded = mGetSuggestedTool != null && mToolboxItemStackHandlerGetStackInSlot != null
                    && mToolboxItemStackHandlerGetSlots != null
                    && mSendChangeToolPacket != null;
            } else {
                toolboxLoaded = false;
            }

            gtLoaded = true;
        } catch (Exception e) {
            // Catch-all for unexpected errors (e.g. SecurityException from setAccessible).
            gtLoaded = false;
            toolboxLoaded = false;
            e.printStackTrace();
        }
    }

    /** Returns {@code true} when GT5 reflection initialisation succeeded. */
    public static boolean isLoaded() {
        return gtLoaded;
    }

    // ── Tool detection ───────────────────────────────────────────────────────

    public static boolean isGTTool(ItemStack stack) {
        if (!gtLoaded || stack == null) return false;
        Item item = stack.getItem();
        return item != null && classMetaGeneratedTool.isInstance(item);
    }

    public static boolean isGTToolbox(ItemStack stack) {
        if (!gtLoaded || !toolboxLoaded || stack == null) return false;
        Item item = stack.getItem();
        return item != null && classItemGTToolbox.isInstance(item);
    }

    // ── GT-tool block mining ─────────────────────────────────────────────────

    public static boolean canGTToolMineBlock(ItemStack tool, Block block, int meta) {
        if (!gtLoaded || tool == null || block == null) return false;
        try {
            Object toolStats = mGetToolStats.invoke(tool.getItem(), tool);
            if (toolStats == null) return false;
            return (boolean) mIsMinableBlock.invoke(toolStats, block, meta);
        } catch (IllegalAccessException | InvocationTargetException ignored) {
            return false;
        }
    }

    public static int getGTToolHarvestLevel(ItemStack tool, String toolClass) {
        if (!gtLoaded || tool == null) return -1;
        if (toolClass != null && !toolClass.isEmpty()) {
            // A specific tool class was requested: only the item's own harvest level
            // for that class counts. Falling back to getBaseQuality here would let a
            // wrench claim a pickaxe level just because it has a generic quality.
            return tool.getItem()
                .getHarvestLevel(tool, toolClass);
        }
        // No specific tool class: use base quality as the generic harvest level.
        try {
            Object toolStats = mGetToolStats.invoke(tool.getItem(), tool);
            if (toolStats == null) return -1;
            return (int) mGetBaseQuality.invoke(toolStats);
        } catch (IllegalAccessException | InvocationTargetException ignored) {
            return -1;
        }
    }

    // ── GT-tool combat ───────────────────────────────────────────────────────

    public static float getGTToolAttackDamage(ItemStack tool) {
        if (!gtLoaded || tool == null) return 1.0F;
        try {
            return (float) mGetToolCombatDamage.invoke(tool.getItem(), tool);
        } catch (IllegalAccessException | InvocationTargetException ignored) {
            return 1.0F;
        }
    }

    // ── Toolbox API ──────────────────────────────────────────────────────────

    public static int getToolboxBestInternalSlot(ItemStack toolbox, EntityPlayer player, Block block, int meta) {
        if (!gtLoaded || !toolboxLoaded || toolbox == null || player == null) return -1;
        try {
            Object pickResults = mGetSuggestedTool.invoke(null, player);
            if (pickResults == null) return -1;
            if (mPickResultsForceDeselect != null) {
                if ((boolean) mPickResultsForceDeselect.invoke(pickResults)) return -1;
            }
            @SuppressWarnings("unchecked")
            List<Enum<?>> slots = (List<Enum<?>>) mPickResultsSuggestedTools.invoke(pickResults);
            if (slots == null || slots.isEmpty() || !ensureToolboxSlotLayout()) return -1;
            Object bestSlot = slots.get(0);
            Object slotIdValue = mToolboxSlotGetSlotID.invoke(bestSlot);
            if (!(slotIdValue instanceof Number)) return -1;
            int slotId = ((Number) slotIdValue).intValue();
            if (!isSelectableToolboxSlot(slotId)) return -1;
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            ItemStack internalTool = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
            return (internalTool != null && internalTool.getItem() != null && isGTTool(internalTool)) ? slotId : -1;
        } catch (IllegalAccessException | InvocationTargetException | InstantiationException
            | NoSuchMethodException ignored) {
            return -1;
        }
    }

    /**
     * Lazily resolves GT's activatable tool slot IDs. Lazy because {@code ToolboxSlot}'s static init reads
     * GT registries, which may not be ready during EZMiner's early {@link #init()}.
     */
    private static boolean ensureToolboxSlotLayout() {
        if (toolboxSlotLayoutResolved) return toolboxSlotLayoutAvailable;
        synchronized (INIT_LOCK) {
            if (toolboxSlotLayoutResolved) return toolboxSlotLayoutAvailable;
            try {
                Class<?> classToolboxSlot = SafeReflection.forName("gregtech.api.enums.ToolboxSlot");
                mToolboxSlotGetSlotID = SafeReflection.getMethod(classToolboxSlot, "getSlotID");
                Field toolSlotsField = SafeReflection.getField(classToolboxSlot, "TOOL_SLOTS");
                if (classToolboxSlot != null && mToolboxSlotGetSlotID != null && toolSlotsField != null) {
                    Object raw = toolSlotsField.get(null);
                    if (raw instanceof Iterable<?>) {
                        int maxSlotId = -1;
                        List<Integer> slotIds = new ArrayList<>();
                        for (Object slot : (Iterable<?>) raw) {
                            Object slotIdValue = slot == null ? null : mToolboxSlotGetSlotID.invoke(slot);
                            if (!(slotIdValue instanceof Number)) continue;
                            int slotId = ((Number) slotIdValue).intValue();
                            if (slotId < 0) continue;
                            slotIds.add(slotId);
                            if (slotId > maxSlotId) maxSlotId = slotId;
                        }
                        if (!slotIds.isEmpty()) {
                            boolean[] slotMap = new boolean[maxSlotId + 1];
                            int[] slotArray = new int[slotIds.size()];
                            for (int i = 0; i < slotArray.length; i++) {
                                slotArray[i] = slotIds.get(i);
                                slotMap[slotArray[i]] = true;
                            }
                            selectableToolboxSlotIds = slotArray;
                            selectableToolboxSlotMap = slotMap;
                            toolboxSlotLayoutAvailable = true;
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                toolboxSlotLayoutAvailable = false;
            }
            toolboxSlotLayoutResolved = true;
            return toolboxSlotLayoutAvailable;
        }
    }

    /** True when {@code slotId} is a slot GT's {@code CHANGE_ACTIVE_TOOL} handler accepts. */
    private static boolean isSelectableToolboxSlot(int slotId) {
        if (slotId < 0 || !ensureToolboxSlotLayout()) return false;
        boolean[] slotMap = selectableToolboxSlotMap;
        return slotId < slotMap.length && slotMap[slotId];
    }

    /**
     * Finds the best internal toolbox slot that can harvest the target block. Only GT-activatable tool slots
     * ({@code ToolboxSlot.TOOL_SLOTS}) holding a real {@code MetaGeneratedTool} are considered: GT ignores selections
     * for other slots, and a non-tool stack (e.g. the battery, {@code MetaGeneratedItem01}) crashes GT's tool renderer.
     *
     * @return internal slot id, or -1 if no activatable internal tool can harvest the block
     */
    public static int findBestToolboxSlotForBlock(ItemStack toolbox, Block block, int meta) {
        return findBestToolboxSlotForBlock(toolbox, block, meta, tool -> true);
    }

    public static int findBestToolboxSlotForBlock(ItemStack toolbox, Block block, int meta,
        Predicate<ItemStack> canSurvive) {
        if (!gtLoaded || !toolboxLoaded
            || toolbox == null
            || block == null
            || mToolboxItemStackHandlerGetSlots == null
            || !ensureToolboxSlotLayout()) {
            return -1;
        }
        try {
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            int slots = ((Number) mToolboxItemStackHandlerGetSlots.invoke(handler)).intValue();
            int best = -1;
            long bestRemaining = -1;
            for (int slotId : selectableToolboxSlotIds) {
                if (slotId < 0 || slotId >= slots) continue;
                ItemStack internal = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
                if (internal == null || internal.getItem() == null) continue;
                // GT only renders/delegates real MetaGeneratedTool entries.
                if (!isGTTool(internal)) continue;
                if (!ToolHarvestEligibility.isEligible(internal, block, meta) || !canSurvive.test(internal)) continue;
                long remaining = ToolHarvestEligibility.remainingDurability(internal);
                if (remaining > bestRemaining) {
                    bestRemaining = remaining;
                    best = slotId;
                }
            }
            return best;
        } catch (RuntimeException | LinkageError | ReflectiveOperationException ignored) {
            return -1;
        }
    }

    public static int getSelectedToolboxSlot(ItemStack toolbox) {
        if (!isGTToolbox(toolbox)) return -1;
        String key = currentToolKey();
        NBTTagCompound tag = toolbox.getTagCompound();
        return key != null && tag != null && tag.hasKey(key) ? tag.getInteger(key) : -1;
    }

    public static ItemStack getToolboxTool(ItemStack toolbox, int slotId) {
        if (!isGTToolbox(toolbox) || !isSelectableToolboxSlot(slotId)) return null;
        try {
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            int slots = ((Number) mToolboxItemStackHandlerGetSlots.invoke(handler)).intValue();
            if (slotId >= slots) return null;
            ItemStack tool = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
            return isGTTool(tool) ? tool : null;
        } catch (RuntimeException | LinkageError | ReflectiveOperationException ignored) {
            return null;
        }
    }

    /** Applies GT's selected-slot tag on the server before synchronizing the toolbox. */
    public static boolean selectToolboxTool(ItemStack toolbox, int slotId) {
        if (getToolboxTool(toolbox, slotId) == null) return false;
        String key = currentToolKey();
        if (key == null) return false;
        NBTTagCompound tag = toolbox.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
            toolbox.setTagCompound(tag);
        }
        tag.setInteger(key, slotId);
        return true;
    }

    public static int getToolboxInternalToolHarvestLevel(ItemStack toolbox, int slotId, String toolClass) {
        if (!gtLoaded || !toolboxLoaded || toolbox == null || !isSelectableToolboxSlot(slotId)) return -1;
        try {
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            ItemStack internalTool = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
            if (internalTool == null || !isGTTool(internalTool)) return -1;
            return internalTool.getItem()
                .getHarvestLevel(internalTool, toolClass);
        } catch (IllegalAccessException | InvocationTargetException | InstantiationException
            | NoSuchMethodException ignored) {
            return -1;
        }
    }

    /**
     * Returns the dig speed of a toolbox's internal tool on the target block.
     */
    public static float getToolboxInternalToolDigSpeed(ItemStack toolbox, int slotId, Block block, int meta) {
        if (!gtLoaded || !toolboxLoaded || toolbox == null || block == null || !isSelectableToolboxSlot(slotId)) {
            return 0F;
        }
        try {
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            ItemStack internalTool = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
            if (internalTool == null || internalTool.getItem() == null || !isGTTool(internalTool)) return 0F;
            return internalTool.getItem()
                .getDigSpeed(internalTool, block, meta);
        } catch (IllegalAccessException | InvocationTargetException | InstantiationException
            | NoSuchMethodException ignored) {
            return 0F;
        }
    }

    public static boolean canToolboxMineBlock(ItemStack toolbox, EntityPlayer player, Block block, int meta) {
        return findBestToolboxSlotForBlock(toolbox, block, meta) >= 0;
    }

    /**
     * Changes the toolbox's active internal tool through GT's own {@code sendChangeToolPacket}. {@code -1} is GT's
     * {@code NO_TOOL_SELECTED}; every other id must be a real tool slot (see {@link #findBestToolboxSlotForBlock}).
     *
     * @param inventorySlot the toolbox's inventory slot index (hotbar or main inventory)
     */
    public static void setToolboxSelectedTool(int inventorySlot, int slotId) {
        if (!gtLoaded || !toolboxLoaded || mSendChangeToolPacket == null) return;
        if (slotId != -1 && !isSelectableToolboxSlot(slotId)) return;
        try {
            mSendChangeToolPacket.invoke(null, inventorySlot, slotId);
        } catch (IllegalAccessException | InvocationTargetException ignored) {}
    }

    /**
     * Client-side self-heal for a toolbox whose stored current-tool slot no longer holds a real GT tool (e.g. the
     * battery slot picked by older EZMiner builds, an empty slot or an out-of-range id). GT's renderer casts the
     * selected stack to {@code MetaGeneratedTool}, so such a selection crashes the client; this clears the local NBT
     * immediately and asks GT to deselect the same slot on the server.
     *
     * @param inventorySlot the toolbox's inventory slot index (used for the GT deselect packet)
     * @return {@code true} when a repair was performed
     */
    public static boolean repairInvalidToolboxSelection(int inventorySlot, ItemStack toolbox) {
        if (!gtLoaded || !toolboxLoaded || toolbox == null || !isGTToolbox(toolbox)) return false;
        String currentToolKey = currentToolKey();
        if (currentToolKey == null) return false;
        NBTTagCompound tag = toolbox.getTagCompound();
        if (tag == null || !tag.hasKey(currentToolKey)) return false;
        try {
            int slotId = tag.getInteger(currentToolKey);
            if (slotId < 0) return false;
            Object handler = classToolboxItemStackHandler.getConstructor(ItemStack.class)
                .newInstance(toolbox);
            int slots = ((Number) mToolboxItemStackHandlerGetSlots.invoke(handler)).intValue();
            if (slotId < slots) {
                ItemStack internal = (ItemStack) mToolboxItemStackHandlerGetStackInSlot.invoke(handler, slotId);
                if (internal != null && internal.getItem() != null && isGTTool(internal)) return false;
            }
            tag.removeTag(currentToolKey);
            if (tag.hasNoTags()) toolbox.setTagCompound(null);
            setToolboxSelectedTool(inventorySlot, -1);
            return true;
        } catch (RuntimeException | LinkageError | ReflectiveOperationException ignored) {
            return false;
        }
    }

    /** Lazily reads {@code ItemGTToolbox.CURRENT_TOOL_KEY} (its class init must not run during {@link #init()}). */
    private static String currentToolKey() {
        if (currentToolKeyResolved) return mCurrentToolKey;
        synchronized (INIT_LOCK) {
            if (!currentToolKeyResolved) {
                try {
                    Field field = SafeReflection.getField(classItemGTToolbox, "CURRENT_TOOL_KEY");
                    mCurrentToolKey = field == null ? null : (String) field.get(null);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    mCurrentToolKey = null;
                }
                currentToolKeyResolved = true;
            }
        }
        return mCurrentToolKey;
    }

    // ── Vanilla attack-damage helpers ────────────────────────────────────────

    public static float getVanillaAttackDamage(ItemStack stack) {
        if (stack == null) return 1.0F;
        Item item = stack.getItem();
        for (String fieldName : SWORD_DAMAGE_FIELDS) {
            try {
                java.lang.reflect.Field f = item.getClass()
                    .getField(fieldName);
                return f.getFloat(item);
            } catch (NoSuchFieldException | IllegalAccessException ignored) {}
        }
        for (String fieldName : TOOL_DAMAGE_FIELDS) {
            try {
                java.lang.reflect.Field f = item.getClass()
                    .getField(fieldName);
                return f.getFloat(item);
            } catch (NoSuchFieldException | IllegalAccessException ignored) {}
        }
        return 1.0F;
    }

    public static boolean isPotentialWeapon(ItemStack stack) {
        if (stack == null) return false;
        return getVanillaAttackDamage(stack) > 1.5F || isGTTool(stack);
    }

    /**
     * Returns {@code true} for GT tools that are actual weapons (knife,
     * butchery knife), not mining/utility tools that happen to have non-zero
     * attack damage (hammer, wrench, etc.).
     */
    public static boolean isGTWeapon(ItemStack stack) {
        if (!gtLoaded || stack == null) return false;
        try {
            Object toolStats = mGetToolStats.invoke(stack.getItem(), stack);
            if (toolStats == null) return false;
            String className = toolStats.getClass()
                .getSimpleName()
                .toLowerCase();
            return className.contains("knife") || className.contains("butchery");
        } catch (IllegalAccessException | InvocationTargetException ignored) {
            return false;
        }
    }
}
