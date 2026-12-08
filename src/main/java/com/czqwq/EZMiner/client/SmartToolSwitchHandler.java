package com.czqwq.EZMiner.client;

import java.util.Comparator;
import java.util.Objects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.MovingObjectPosition.MovingObjectType;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;

import com.czqwq.EZMiner.ClientProxy;
import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.compat.GT5ToolCompat;
import com.czqwq.EZMiner.compat.GT5ToolDurabilityBridge;
import com.czqwq.EZMiner.compat.TinkersConstructCompat;
import com.czqwq.EZMiner.network.PacketToolSwapFinalize;
import com.czqwq.EZMiner.network.PacketToolSwapRequest;
import com.czqwq.EZMiner.toolswap.ToolSwapTarget;
import com.czqwq.EZMiner.utils.ToolHarvestEligibility;
import com.github.bsideup.jabel.Desugar;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Client input, tool ranking and mouse-wheel cycling for smart tool switching. */
@SideOnly(Side.CLIENT)
public class SmartToolSwitchHandler {

    public static final KeyBinding KEY_SMART_TOOL_SWITCH = new KeyBinding(
        "key.ezminer.smartToolSwitch",
        Keyboard.KEY_R,
        "key.categories.ezminer");

    private static final int RESCAN_INTERVAL = 5;
    private static final int REQUEST_TIMEOUT = 20;
    private static final Comparator<RankedTool> TOOL_ORDER = Comparator.comparingInt(RankedTool::harvestLevel)
        .thenComparing(
            Comparator.comparingInt(RankedTool::preference)
                .reversed())
        .thenComparingInt(RankedTool::durability);

    private NetHandlerPlayClient connection;
    private EntityPlayer player;
    private World world;
    private boolean wasHolding;
    private boolean toggled;
    private boolean tempDisabled;
    private int activationMode = -1;
    private boolean fullInventory;

    private ToolSwapTarget lastTarget;
    private ToolSwapTarget restoredTarget;
    private boolean lastDurabilityScoring;
    private String lastPreferenceConfig;
    private String[] preferences = new String[0];
    // Indexed by original slot, so borrowing a tool into the hotbar does not move it in the wheel's cycle.
    private final int[] physicalSlots = new int[36];
    private boolean mayHaveBorrowed;
    private PendingSwap pendingSwap;
    private int nextRequestId;
    private int clientTick;
    private int nextRescanTick;

    public boolean isActive() {
        return Config.smartToolSwitchEnabled && toggled && !tempDisabled;
    }

    @SubscribeEvent
    public void onInput(InputEvent event) {
        refreshActivation(Minecraft.getMinecraft());
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        clientTick++;
        Minecraft mc = Minecraft.getMinecraft();
        refreshActivation(mc);
        if (pendingSwap != null && clientTick - pendingSwap.expiresAt() >= 0) {
            pendingSwap = null;
            resetSlotOrder();
        }

        if (!isActive() || !canPlay(mc) || player.isUsingItem() || isChainOperating()) {
            lastTarget = null;
            return;
        }
        ToolSwapTarget target = lookTarget(mc);
        if (!Objects.equals(restoredTarget, target)) restoredTarget = null;
        if (target == null) {
            lastTarget = null;
            return;
        }
        if (restoredTarget != null || pendingSwap != null) return;

        boolean newTarget = !target.equals(lastTarget) || lastDurabilityScoring != Config.smartToolSwitchDurabilityScore
            || !Objects.equals(lastPreferenceConfig, Config.preferredTools);
        int currentSlot = player.inventory.currentItem;
        if (!newTarget) {
            if (clientTick - nextRescanTick < 0) return;
            if (isSelectedToolUsable(currentSlot, target)) {
                nextRescanTick = clientTick + RESCAN_INTERVAL;
                return;
            }
        }

        rememberTarget(target);
        RankedTool best = null;
        for (int slot = 0; slot < scanEnd(); slot++) {
            ItemStack stack = player.inventory.mainInventory[slot];
            ItemStack tool = eligibleTool(stack, target);
            if (tool == null) continue;
            RankedTool candidate = new RankedTool(
                slot,
                harvestRank(stack, tool, target),
                preference(stack),
                lastDurabilityScoring ? durabilityPercent(tool) : 0);
            if (best == null || TOOL_ORDER.compare(candidate, best) > 0) best = candidate;
        }
        if (best != null) select(best.slot(), target);
    }

    @SubscribeEvent
    public void onMouseEvent(MouseEvent event) {
        if (event.dwheel == 0 && (event.button != 0 || !event.buttonstate)) return;
        Minecraft mc = Minecraft.getMinecraft();
        refreshActivation(mc);
        if (!canPlay(mc)) return;
        if (event.button == 0 && event.buttonstate
            && (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT))) {
            if (Config.smartToolSwitchEnabled && (toggled || tempDisabled)
                && (mc.objectMouseOver == null || mc.objectMouseOver.typeOfHit == MovingObjectType.MISS)) {
                tempDisabled = !tempDisabled;
                if (tempDisabled) finishBorrows();
                player.addChatMessage(
                    new ChatComponentTranslation(
                        tempDisabled ? "ezminer.smartToolSwitch.tempDisabled"
                            : "ezminer.smartToolSwitch.tempReEnabled"));
            }
            return;
        }
        if (!isActive() || event.dwheel == 0 || player.isUsingItem() || isChainOperating()) return;
        ToolSwapTarget target = lookTarget(mc);
        if (target == null) return;

        int current = player.inventory.currentItem;
        int slots = scanEnd();
        int start = fullInventory ? logicalSlot(current) : current;
        int step = event.dwheel > 0 ? -1 : 1;
        int usable = eligibleTool(player.inventory.mainInventory[current], target) == null ? 0 : 1;
        int next = -1;
        for (int offset = 1; offset < slots; offset++) {
            int index = Math.floorMod(start + step * offset, slots);
            int slot = fullInventory ? physicalSlots[index] : index;
            if (eligibleTool(player.inventory.mainInventory[slot], target) == null) continue;
            if (next < 0) next = slot;
            if (++usable < 2) continue;
            event.setCanceled(true);
            if (pendingSwap == null) {
                restoredTarget = null;
                rememberTarget(target);
                select(next, target);
            }
            return;
        }
    }

    private void refreshActivation(Minecraft mc) {
        if (connection != mc.getNetHandler()) {
            connection = mc.getNetHandler();
            toggled = false;
            wasHolding = false;
            tempDisabled = false;
            activationMode = Config.smartToolSwitchActivationMode;
            fullInventory = Config.smartToolSwitchFullInventory;
        }
        if (player != mc.thePlayer || world != mc.theWorld) {
            player = mc.thePlayer;
            world = mc.theWorld;
            mayHaveBorrowed = false;
            clearSelection();
        }

        boolean enabled = Config.smartToolSwitchEnabled;
        boolean holding = enabled && canPlay(mc) && KEY_SMART_TOOL_SWITCH.getIsKeyPressed();
        boolean wasToggled = toggled;
        if (!enabled || activationMode != Config.smartToolSwitchActivationMode) {
            toggled = false;
            tempDisabled = false;
            activationMode = Config.smartToolSwitchActivationMode;
            wasHolding = holding;
        }
        if (enabled) {
            if (activationMode == 1) {
                if (holding && !wasHolding) toggled = !toggled;
            } else {
                toggled = holding;
            }
        }
        wasHolding = holding;

        if ((wasToggled && !toggled) || (fullInventory && !Config.smartToolSwitchFullInventory)) finishBorrows();
        if (wasToggled != toggled && player != null && enabled) printToggleMessage(player, toggled);
        fullInventory = Config.smartToolSwitchFullInventory;
    }

    private static boolean canPlay(Minecraft mc) {
        return mc.thePlayer != null && mc.theWorld != null
            && mc.currentScreen == null
            && mc.inGameHasFocus
            && mc.thePlayer.isEntityAlive();
    }

    private static boolean isChainOperating() {
        return ((ClientProxy) EZMiner.proxy).clientState.chainClientState.inOperate;
    }

    private static ToolSwapTarget lookTarget(Minecraft mc) {
        MovingObjectPosition hit = mc.objectMouseOver;
        return hit == null || hit.typeOfHit != MovingObjectType.BLOCK ? null
            : ToolSwapTarget.find(mc.theWorld, hit.blockX, hit.blockY, hit.blockZ);
    }

    private int scanEnd() {
        return fullInventory ? player.inventory.mainInventory.length : InventoryPlayer.getHotbarSize();
    }

    private ItemStack eligibleTool(ItemStack stack, ToolSwapTarget target) {
        if (GT5ToolCompat.isGTToolbox(stack)) {
            int internal = GT5ToolCompat.findBestToolboxSlotForBlock(
                stack,
                target.block(),
                target.meta(),
                tool -> player.capabilities.isCreativeMode || target.canSurvive(tool, world));
            return GT5ToolCompat.getToolboxTool(stack, internal);
        }
        return isUsable(stack, target) ? stack : null;
    }

    private boolean isUsable(ItemStack tool, ToolSwapTarget target) {
        return ToolHarvestEligibility.isEligible(tool, target.block(), target.meta())
            && (player.capabilities.isCreativeMode || target.canSurvive(tool, world));
    }

    private boolean isSelectedToolUsable(int slot, ToolSwapTarget target) {
        ItemStack held = player.inventory.mainInventory[slot];
        if (GT5ToolCompat.isGTToolbox(held)) {
            held = GT5ToolCompat.getToolboxTool(held, GT5ToolCompat.getSelectedToolboxSlot(held));
        }
        return isUsable(held, target);
    }

    private void select(int slot, ToolSwapTarget target) {
        ItemStack stack = player.inventory.mainInventory[slot];
        int anchor = player.inventory.currentItem;
        boolean toolbox = GT5ToolCompat.isGTToolbox(stack);
        if (slot < InventoryPlayer.getHotbarSize() && !toolbox) {
            player.inventory.currentItem = slot;
            return;
        }
        if (connection == null || (slot == anchor && isSelectedToolUsable(slot, target))) return;

        int requestId = ++nextRequestId;
        pendingSwap = new PendingSwap(requestId, anchor, slot, clientTick + REQUEST_TIMEOUT);
        mayHaveBorrowed |= slot >= InventoryPlayer.getHotbarSize();
        EZMiner.network.network.sendToServer(
            new PacketToolSwapRequest(target.x(), target.y(), target.z(), slot, player.dimension, anchor, requestId));
    }

    public void onSwapResult(int requestId, boolean applied) {
        PendingSwap swap = pendingSwap;
        if (swap == null || swap.requestId() != requestId) return;
        pendingSwap = null;
        if (!applied || swap.source() < InventoryPlayer.getHotbarSize()) return;
        int anchor = logicalSlot(swap.anchor());
        int source = logicalSlot(swap.source());
        physicalSlots[anchor] = swap.source();
        physicalSlots[source] = swap.anchor();
    }

    public void onToolBreakHandoff(long handoffId, int dimension) {
        Minecraft mc = Minecraft.getMinecraft();
        refreshActivation(mc);
        if (!isActive() || !canPlay(mc) || connection == null || player.dimension != dimension || player.isUsingItem())
            return;
        mayHaveBorrowed |= fullInventory;
        EZMiner.network.network.sendToServer(PacketToolSwapRequest.acceptHandoff(handoffId, dimension, fullInventory));
    }

    public void onChainEnded() {
        boolean borrowed = mayHaveBorrowed;
        mayHaveBorrowed = pendingSwap != null && pendingSwap.source() >= InventoryPlayer.getHotbarSize();
        clearSelection();
        if (borrowed) restoredTarget = lookTarget(Minecraft.getMinecraft());
    }

    private void rememberTarget(ToolSwapTarget target) {
        lastTarget = target;
        nextRescanTick = clientTick + RESCAN_INTERVAL;
        lastDurabilityScoring = Config.smartToolSwitchDurabilityScore;
        if (!Objects.equals(lastPreferenceConfig, Config.preferredTools)) {
            lastPreferenceConfig = Config.preferredTools;
            preferences = lastPreferenceConfig == null ? new String[0] : lastPreferenceConfig.split(",");
            for (int index = 0; index < preferences.length; index++) {
                preferences[index] = preferences[index].trim();
            }
        }
    }

    private static int harvestRank(ItemStack stack, ItemStack tool, ToolSwapTarget target) {
        if (stack.getItem() instanceof ItemShears) return Integer.MAX_VALUE;
        String harvestTool = target.block()
            .getHarvestTool(target.meta());
        int level = GT5ToolCompat.isGTTool(tool) ? GT5ToolCompat.getGTToolHarvestLevel(tool, harvestTool)
            : tool.getItem()
                .getHarvestLevel(tool, harvestTool);
        return Math.max(0, level);
    }

    private int preference(ItemStack stack) {
        if (preferences.length == 0) return 0;
        String name = Item.itemRegistry.getNameForObject(stack.getItem());
        for (int index = 0; index < preferences.length; index++) {
            if (preferences[index].equals(name)) return index;
        }
        return preferences.length;
    }

    private static int durabilityPercent(ItemStack tool) {
        long remaining = ToolHarvestEligibility.remainingDurability(tool);
        if (remaining == Long.MAX_VALUE) return 100;
        long max = tool.getMaxDamage();
        if (TinkersConstructCompat.isTiCTool(tool)) {
            max = TinkersConstructCompat.maxDurability(tool);
        } else if (GT5ToolCompat.isGTTool(tool)) {
            max = GT5ToolDurabilityBridge.maxDurability(tool);
        }
        return max <= 0 ? 100 : (int) Math.min(100, 100.0D * remaining / max);
    }

    private void finishBorrows() {
        if (mayHaveBorrowed && connection != null && player != null) {
            EZMiner.network.network.sendToServer(new PacketToolSwapFinalize());
        }
        mayHaveBorrowed = false;
        clearSelection();
    }

    private void clearSelection() {
        lastTarget = null;
        restoredTarget = null;
        pendingSwap = null;
        resetSlotOrder();
    }

    private void resetSlotOrder() {
        for (int slot = 0; slot < physicalSlots.length; slot++) physicalSlots[slot] = slot;
    }

    private int logicalSlot(int physical) {
        for (int slot = 0; slot < physicalSlots.length; slot++) {
            if (physicalSlots[slot] == physical) return slot;
        }
        return physical;
    }

    private static void printToggleMessage(EntityPlayer player, boolean enabled) {
        String status = I18n.format(enabled ? "ezminer.smartToolSwitch.enabled" : "ezminer.smartToolSwitch.disabled");
        player.addChatMessage(new ChatComponentTranslation("ezminer.smartToolSwitch.toggle", status));
    }

    public void registry() {
        resetSlotOrder();
        ClientRegistry.registerKeyBinding(KEY_SMART_TOOL_SWITCH);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Desugar
    private record RankedTool(int slot, int harvestLevel, int preference, int durability) {}

    @Desugar
    private record PendingSwap(int requestId, int anchor, int source, int expiresAt) {}
}
