package com.czqwq.EZMiner.core;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;

import org.joml.Vector3i;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.chain.execution.BlockSwapModeHandler;
import com.czqwq.EZMiner.chain.execution.ChainDropCollector;
import com.czqwq.EZMiner.chain.execution.CooldownTracker;
import com.czqwq.EZMiner.chain.execution.LightGameModeHandler;
import com.czqwq.EZMiner.chain.execution.MinesweeperModeHandler;
import com.czqwq.EZMiner.chain.execution.PlantingModeHandler;
import com.czqwq.EZMiner.chain.execution.ProspectModeHandler;
import com.czqwq.EZMiner.chain.execution.SudokuModeHandler;
import com.czqwq.EZMiner.chain.execution.VisualProspectingBridge;
import com.czqwq.EZMiner.chain.execution.XPDropHandler;
import com.czqwq.EZMiner.chain.planning.ChainPreCalcCache;
import com.czqwq.EZMiner.chain.planning.ChainPreCalcCache.CachedEntry;
import com.czqwq.EZMiner.chain.planning.ChainPreCalcEngine;
import com.czqwq.EZMiner.chain.state.ChainPlayerState;
import com.czqwq.EZMiner.chain.state.ChainSession;
import com.czqwq.EZMiner.compat.TinkersConstructLevelingBridge;
import com.czqwq.EZMiner.core.founder.CropFounder;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Per-player chain mining manager.
 * Listens for block break events and manages the operator lifecycle.
 * All mutation happens on the server thread.
 */
public class Manager {

    /**
     * True when the Bandit mod (vein-mining mod) is present on this installation.
     *
     * <p>
     * Bandit collects drops by intercepting {@code EntityJoinWorldEvent} inside a
     * {@code HarvestCollector.withHarvestCollectorScope} wrapper. EZMiner's
     * {@link #onHarvestDrops} runs at {@code LOWEST} priority and clears
     * {@code event.drops} before Minecraft can spawn the {@code EntityItem}s that
     * Bandit expects to intercept. This causes Bandit to receive zero drops and
     * items to disappear. When Bandit is present, EZMiner therefore skips its own
     * drop-collection logic so that Bandit can handle drops normally.
     */
    private static final boolean BANDIT_LOADED = Loader.isModLoaded("bandit");

    public final UUID playerUUID;
    public EntityPlayerMP player;
    public final MinerConfig pConfig;
    public final MinerModeState minerModeState;

    public BaseOperator operator = null;
    public volatile ChainSession activeSession = null;

    /**
     * Position of the first block broken in this chain; used as the drop-spawn point when {@code dropToPlayer} is
     * false.
     */
    public Vector3i originPos = null;

    /**
     * Collected drops during the current chain operation.
     *
     * <p>
     * Uses a fast O(1) map for items without NBT and a short fallback list for
     * NBT-bearing items. See {@link com.czqwq.EZMiner.chain.execution.ChainDropCollector}
     * for details.
     */
    private final ChainDropCollector dropCollector = new ChainDropCollector();
    private final MinesweeperModeHandler minesweeperHandler = new MinesweeperModeHandler();
    private final LightGameModeHandler lightGameHandler = new LightGameModeHandler();
    private final SudokuModeHandler sudokuHandler = new SudokuModeHandler();
    private final BlockSwapModeHandler blockSwapHandler = new BlockSwapModeHandler();
    private final ProspectModeHandler prospectHandler = new ProspectModeHandler();
    private final PlantingModeHandler plantingHandler = new PlantingModeHandler();

    // ── Pre-calculation engine for cached chain sub-modes ──
    //
    // The BFS runs directly on the server thread (inside onWorldTick), processing a
    // limited number of candidates per tick. This avoids the Hodgepodge
    // ServerThreadLongHashMap off-thread warning that background founder threads
    // trigger on every blockExists() / chunkExists() call.
    //
    // Encapsulated in ChainPreCalcEngine (chain/planning/) — decoupled from Manager
    // so the BFS logic is independently testable and the chain subsystem owns all
    // planning concerns.

    /** Per-player server-thread BFS engine for cached chain pre-calculation. */
    private final ChainPreCalcEngine preCalcEngine = new ChainPreCalcEngine();

    public Manager(EntityPlayerMP player) {
        this.player = player;
        this.playerUUID = player.getUniqueID();
        ChainPlayerState state = state();
        this.pConfig = state.minerConfig;
        this.minerModeState = state.minerModeState;
    }

    // ===== Block Break Trigger =====

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!isSamePlayer(event.getPlayer())) return;
        if (isInOperate() || !isKeyPressed()) return;
        if (isSpecialMinesweeperMode()) return;
        if (isSpecialLightGameMode()) return;
        if (isSpecialCropMode()) return;
        if (isBlockSwapMode()) return;
        if (isSpecialProspectMode()) return;
        if (isSpecialPlantMode()) return;
        // Cooldown check: prevent starting a new chain while cooldown is active
        if (CooldownTracker.isOnCooldown((EntityPlayerMP) event.getPlayer())) return;
        // For cached chain modes, try to use the pre-calculated cache first.
        if (isCachedChainMode()) {
            Vector3i pos = new Vector3i(event.x, event.y, event.z);
            if (tryStartCachedChain(pos, (EntityPlayerMP) event.getPlayer())) return;
            // Cache miss — the pre-calculation is preserved for the next attempt
            // (the player may have aimed at a slightly different block; the next
            // break of a matching-type block within range will still hit the cache).
            // Fall through to normal chain start with a fresh founder.
        }
        startChain(new Vector3i(event.x, event.y, event.z), (EntityPlayerMP) event.getPlayer());
    }

    // Must receive canceled events because some crop/interaction mods cancel
    // RIGHT_CLICK_BLOCK before EZMiner runs; we still need to start chain harvest.
    // The guard below distinguishes "EZMiner runs before vanilla" (isCanceled() == false) from
    // "a protection/claim mod already denied this interaction" (isCanceled() == true), which
    // must NOT be turned into a chain.
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onCropRightClick(PlayerInteractEvent event) {
        if (event.isCanceled()) return;
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        if (!isSamePlayer(event.entityPlayer)) return;
        if (isInOperate() || !isKeyPressed()) return;
        if (!isSpecialCropMode()) return;
        // Cooldown check: prevent starting a new crop chain while cooldown is active
        if (CooldownTracker.isOnCooldown((EntityPlayerMP) event.entityPlayer)) return;
        if (!CropFounder.isMatureCrop(event.entityPlayer.worldObj, event.x, event.y, event.z)) return;
        startChain(new Vector3i(event.x, event.y, event.z), (EntityPlayerMP) event.entityPlayer);
        // Explicitly consume the interaction so vanilla/sibling handlers do not
        // perform a second single-crop right-click harvest.
        event.useBlock = Result.DENY;
        event.useItem = Result.DENY;
        event.setCanceled(true);
    }

    // ── Block swap debounce ──
    private long lastBlockSwapEncodedPos = Long.MIN_VALUE;
    private long lastBlockSwapTimeMs = 0L;

    private static long encodeSwapPos(int x, int y, int z) {
        return ((long) x << 40) | ((long) z << 8) | (long) (y & 0xFF);
    }

    // The Deepsuck say it "Does NOT require the chain key to be held"
    // I said it "bull shit" — unless we use non-held mode in config,we need press chain key anytime
    // signal. The player right-clicks while in this sub-mode to swap blocks
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onBlockSwapRightClick(PlayerInteractEvent event) {
        if (event.isCanceled()) return;
        if (!isSamePlayer(event.entityPlayer)) return;
        if (isInOperate() || !isKeyPressed()) return;
        if (!isBlockSwapMode()) return;
        // Cooldown check: prevent starting a new block swap while cooldown is active
        if (CooldownTracker.isOnCooldown((EntityPlayerMP) event.entityPlayer)) return;

        final Vector3i targetPos;
        if (event.action == PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            targetPos = new Vector3i(event.x, event.y, event.z);
        } else if (event.action == PlayerInteractEvent.Action.RIGHT_CLICK_AIR) {
            if (event.entityPlayer.worldObj == null) return;
            EntityPlayerMP ep = (EntityPlayerMP) event.entityPlayer;
            MovingObjectPosition mop = ep.rayTrace(5.0D, 1.0F);
            if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
            targetPos = new Vector3i(mop.blockX, mop.blockY, mop.blockZ);
        } else {
            return;
        }

        // Debounce: skip if same position swapped within 150ms
        long now = System.currentTimeMillis();
        long encoded = encodeSwapPos(targetPos.x, targetPos.y, targetPos.z);
        if (encoded == lastBlockSwapEncodedPos && now - lastBlockSwapTimeMs < 150) return;
        lastBlockSwapEncodedPos = encoded;
        lastBlockSwapTimeMs = now;

        originPos = targetPos;
        setInOperate(true);
        try {
            blockSwapHandler.handleSwap((EntityPlayerMP) event.entityPlayer, targetPos);
        } finally {
            flushDrops();
            setInOperate(false);
        }
        event.useBlock = Result.DENY;
        event.useItem = Result.DENY;
        event.setCanceled(true);
    }

    /**
     * Planting mode: while the chain key is held and a plantable item is in hand,
     * a right-click on a soil block plants the whole {@code plantRadius} range via
     * the item's vanilla {@code onItemUse} path (all logic lives in
     * {@link PlantingModeHandler}). Non-plantable hands are left untouched so
     * vanilla interactions keep working.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public void onPlantRightClick(PlayerInteractEvent event) {
        if (event.isCanceled()) return;
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return;
        if (!isSamePlayer(event.entityPlayer)) return;
        if (isInOperate() || !isKeyPressed()) return;
        if (!isSpecialPlantMode()) return;
        // Cooldown check: prevent starting a new planting burst while cooldown is active
        if (CooldownTracker.isOnCooldown((EntityPlayerMP) event.entityPlayer)) return;

        EntityPlayerMP player = (EntityPlayerMP) event.entityPlayer;
        ItemStack held = player.getCurrentEquippedItem();
        if (held == null || !PlantingModeHandler.isPlantable(held)) return; // vanilla single planting

        setInOperate(true);
        int planted;
        try {
            planted = plantingHandler.handlePlant(player, new Vector3i(event.x, event.y, event.z));
        } finally {
            setInOperate(false);
        }
        // Debounced / not plantable → handler returns -1 → do not consume the event.
        if (planted < 0) return;
        event.useBlock = Result.DENY;
        event.useItem = Result.DENY;
        event.setCanceled(true);
    }

    // ===== Drop Collection =====

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHarvestDrops(BlockEvent.HarvestDropsEvent event) {
        if (event.harvester == null || !isSamePlayer(event.harvester)) return;
        if (!isInOperate()) return;
        // When Bandit is loaded it collects drops via EntityJoinWorldEvent inside its own
        // HarvestCollector scope. Clearing event.drops here would prevent those EntityItems
        // from ever being spawned, leaving Bandit with zero drops. Yield to Bandit so that
        // items drop normally and Bandit can intercept them as designed.
        if (BANDIT_LOADED) return;
        dropCollector.collect(event.drops);
        if (Config.dropImmediately) {
            // Flush drops after every harvest instead of batching at chain end.
            // This eliminates the lag spike caused by spawning hundreds of EntityItems
            // simultaneously when a large vein finishes.
            flushCollectedDrops();
        }
    }

    // ===== TiC Auto-Smelt Drop Aggregation =====

    /**
     * Routes Tinkers' Construct auto-smelt drops into the collector during chain
     * operations.
     *
     * <p>
     * TiC's autosmelt hook consumes the block itself and spawns the smelted
     * {@link EntityItem} synchronously inside {@code beforeBlockBreak}, bypassing
     * {@code HarvestDropsEvent} — so {@link ChainDropCollector} never sees it and
     * every item lands where it was mined instead of the player's feet. Ownership
     * is deterministic, not heuristic: the harvest paths pre-register each block
     * position with this player in {@code TinkersConstructLevelingBridge} right
     * before replaying the hooks, and this listener only intercepts items whose
     * join event fires while that registration is live. Other players' drops,
     * other mods' exact-centre spawns and our own flush output never match.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (event.entity.worldObj.isRemote) return;
        if (BANDIT_LOADED) return; // Bandit collects EntityItems itself — yield.
        if (!isInOperate()) return;
        if (event.entity.worldObj != player.worldObj) return;
        if (!(event.entity instanceof EntityItem item)) return;

        // Deterministic attribution: the position must be registered as "about to
        // be replayed through the TiC hooks for this exact player". 1.7.10 fires
        // the join event synchronously inside spawnEntityInWorld, i.e. still
        // inside the bridge call window.
        int x = MathHelper.floor_double(item.posX);
        int y = MathHelper.floor_double(item.posY);
        int z = MathHelper.floor_double(item.posZ);
        if (!TinkersConstructLevelingBridge.isSmeltCandidate(player, x, y, z)) return;

        event.setCanceled(true); // canceled entities never enter the world.
        ItemStack stack = item.getEntityItem();
        if (stack == null || stack.stackSize <= 0) return;
        List<ItemStack> single = new ArrayList<>(1);
        single.add(stack);
        dropCollector.collect(single);
        if (Config.dropImmediately) {
            flushCollectedDrops();
        }
    }

    /** Spawns accumulated drops immediately without the usual end-of-chain guard. */
    private void flushCollectedDrops() {
        if (dropCollector.isEmpty() || player == null || player.worldObj == null) {
            dropCollector.clear();
            return;
        }
        final double spawnX, spawnY, spawnZ;
        if (Config.dropToPlayer || originPos == null) {
            spawnX = player.posX;
            spawnY = player.posY;
            spawnZ = player.posZ;
        } else {
            spawnX = originPos.x + 0.5;
            spawnY = originPos.y + 0.5;
            spawnZ = originPos.z + 0.5;
        }
        dropCollector.flush(player.worldObj, spawnX, spawnY, spawnZ);
    }

    // ===== Tick: flush drops after chain ends =====

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (player == null || event.world != player.worldObj || isInOperate()) return;
        if (isKeyPressed()) {
            tickSpecialMode();
            preCalcEngine.tick(player, pConfig, minerModeState);
            return;
        }
        // Key released: stop any in-progress pre-calculation and flush drops.
        preCalcEngine.stop(player);
        flushDrops();
    }

    /**
     * True when the player's world is available, so pending drops/XP can actually be
     * spawned. Callers about to discard collected drops (e.g.
     * {@code ChainLifecycleService.stopRuntime}) must use this to decide whether to flush
     * first or to keep the collector for a later flush instead of deleting it.
     */
    public boolean canFlushDrops() {
        return player != null && player.worldObj != null;
    }

    public void flushDrops() {
        boolean hasItems = !dropCollector.isEmpty();
        boolean hasXP = XPDropHandler.hasAccumulatedXP(player);
        if (!hasItems && !hasXP) return;
        if (player == null || player.worldObj == null) {
            dropCollector.clear();
            XPDropHandler.clear(player);
            return;
        }
        // dropToPlayer=true → spawn at the player's current feet position (default)
        // dropToPlayer=false → spawn at the center of the first mined block
        final double spawnX, spawnY, spawnZ;
        if (Config.dropToPlayer || originPos == null) {
            spawnX = player.posX;
            spawnY = player.posY;
            spawnZ = player.posZ;
        } else {
            spawnX = originPos.x + 0.5;
            spawnY = originPos.y + 0.5;
            spawnZ = originPos.z + 0.5;
        }
        if (hasItems) {
            if (!Config.enableDropFallbackChain) {
                dropCollector.flush(player.worldObj, spawnX, spawnY, spawnZ);
            } else {
                flushDropsWithFallback(spawnX, spawnY, spawnZ);
            }
        }
        if (hasXP) {
            XPDropHandler.flush(player.worldObj, player, spawnX, spawnY, spawnZ, Config.mergeXPOrbs);
        }
    }

    /**
     * Attempts to flush drops at the primary position, then falls back through
     * respawn point → world spawn → discard with warning.
     */
    private void flushDropsWithFallback(double x, double y, double z) {
        // Level 1: primary position
        if (dropCollector.tryFlush(player.worldObj, x, y, z)) return;

        // Level 2: player respawn / bed location
        ChunkCoordinates fallback = getFallbackSpawn();
        if (fallback != null
            && dropCollector.tryFlush(player.worldObj, fallback.posX + 0.5, fallback.posY + 0.5, fallback.posZ + 0.5)) {
            return;
        }

        // Level 3: world spawn
        ChunkCoordinates worldSpawn = player.worldObj.getSpawnPoint();
        if (worldSpawn != null && dropCollector
            .tryFlush(player.worldObj, worldSpawn.posX + 0.5, worldSpawn.posY + 0.5, worldSpawn.posZ + 0.5)) {
            return;
        }

        // Level 4: discard with warning
        int count = dropCollector.pendingCount();
        if (count > 0) {
            EZMiner.LOG.warn(
                "Drop fallback chain exhausted for player {} — discarding {} drop stacks. "
                    + "Primary chunk may be unloaded.",
                playerUUID,
                count);
            dropCollector.clear();
        }
    }

    /**
     * Resolves the player's respawn point (bed location), returning {@code null}
     * if no bed is set or the bed is obstructed.
     */
    private ChunkCoordinates getFallbackSpawn() {
        try {
            ChunkCoordinates bed = player.getBedLocation(player.dimension);
            if (bed != null) {
                // verifyRespawnCoordinates checks if the bed area is valid (not obstructed).
                ChunkCoordinates verified = EntityPlayer.verifyRespawnCoordinates(
                    (net.minecraft.world.WorldServer) player.worldObj,
                    bed,
                    player.isSpawnForced(player.dimension));
                if (verified != null) return verified;
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Clears all accumulated drops from the drop collector. */
    public void clearDrops() {
        dropCollector.clear();
        XPDropHandler.clear(player);
    }

    // ===== Lifecycle =====

    public void registry() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        MinecraftForge.EVENT_BUS.register(this);
    }

    public void unRegistry() {
        cleanupState();
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        MinecraftForge.EVENT_BUS.unregister(this);
    }

    /**
     * Re-binds this manager to the player entity instance that currently represents the player.
     *
     * <p>
     * Vanilla {@code ServerConfigurationManager.respawnPlayer} creates a <em>new</em>
     * {@code EntityPlayerMP} on every respawn and marks the old one dead; the manager itself is
     * keyed by UUID and survives the respawn. Without this re-bind, {@code player} keeps pointing
     * at the dead entity, so every guard that reads it — most importantly
     * {@link #tickSpecialMode()}'s {@code player.isDead} check — short-circuits for the rest of the
     * session. That is why a single death (e.g. the LootGames minesweeper failure detonation) used
     * to leave both the minesweeper and the sudoku assistant showing "ready" without ever acting.
     * </p>
     *
     * @param player the live player entity after respawn; must belong to the same UUID
     */
    public void rebindPlayer(EntityPlayerMP player) {
        if (player == null) return;
        this.player = player;
    }

    public void cleanupState() {
        preCalcEngine.cleanup();
        ChainPreCalcCache.remove(playerUUID);
        ChainPlayerState state = state();
        state.keyPressed = false;
        state.runtimeState.inOperate = false;
        state.runtimeState.chainedCount = 0;
        state.runtimeState.elapsedMs = 0L;
        state.runtimeState.queuedCandidates = 0;
        state.runtimeState.lastErrorCode = "";
        minesweeperHandler.reset();
        lightGameHandler.reset();
        sudokuHandler.reset();
        blockSwapHandler.reset();
        prospectHandler.reset();
        plantingHandler.reset();
        XPDropHandler.clear(player);
        EZMiner.chainStateService.markSessionStop(playerUUID);
        activeSession = null;
    }

    // ===== Config sync =====

    public void receiveClientConfig(MinerConfig cfg) {
        pConfig.bigRadius = Math.max(0, Math.min(cfg.bigRadius, Config.bigRadius));
        pConfig.blockLimit = Math.max(0, Math.min(cfg.blockLimit, Config.blockLimit));
        pConfig.smallRadius = Math.max(0, Math.min(cfg.smallRadius, Config.smallRadius));
        pConfig.tunnelWidth = Math.max(0, Math.min(cfg.tunnelWidth, Config.tunnelWidth));
        pConfig.logBigRadius = Math.max(0, Math.min(cfg.logBigRadius, Config.logBigRadius));
        pConfig.logBlockLimit = Math.max(0, Math.min(cfg.logBlockLimit, Config.logBlockLimit));
        pConfig.logFuzzyEnabled = Config.logFuzzyEnabled;
        pConfig.useChainDoneMessage = cfg.useChainDoneMessage;
        pConfig.addExhaustion = Config.addExhaustion;
    }

    // ===== Guard =====

    public boolean isSamePlayer(EntityPlayer p) {
        return p.getUniqueID()
            .equals(playerUUID) && p instanceof EntityPlayerMP
            && !p.worldObj.isRemote
            && !(p instanceof FakePlayer);
    }

    /**
     * Starts a new chain operation rooted at {@code pos} for {@code player}.
     *
     * <p>
     * Server thread only. Also exposed to other mods through
     * {@link com.czqwq.EZMiner.api.EZMinerAPI#startChain(java.util.UUID, org.joml.Vector3i)}.
     */
    public void startChain(Vector3i pos, EntityPlayerMP player) {
        if (operator != null) {
            operator.stopImmediately();
            operator = null;
        }
        this.player = player;
        originPos = pos;
        activeSession = EZMiner.chainStateService.markSessionStart(playerUUID, pos, player.dimension);
        setInOperate(true);
        operator = new BaseOperator(pos, this);
        operator.registry();
    }

    public boolean isSpecialCropMode() {
        return minerModeState.mainMode == 2 && minerModeState.specialMode == 1;
    }

    public boolean isSpecialMinesweeperMode() {
        return minerModeState.mainMode == 2 && minerModeState.specialMode == 0;
    }

    public boolean isSpecialSudokuMode() {
        return minerModeState.mainMode == 2 && minerModeState.specialMode == 2;
    }

    public boolean isSpecialLightGameMode() {
        return minerModeState.mainMode == 2 && minerModeState.specialMode == 6;
    }

    public boolean isBlockSwapMode() {
        return Config.enableBlockSwapMode && minerModeState.mainMode == 2 && minerModeState.specialMode == 4;
    }

    public boolean isSpecialProspectMode() {
        // Mirror of isBlockSwapMode: the index is only selectable while VP is
        // available (see MinerModeState.isSpecialModeVisible), so gate here too —
        // the mode index is dynamic, not static.
        return VisualProspectingBridge.isVpAvailable() && minerModeState.mainMode == 2
            && minerModeState.specialMode == 3;
    }

    public boolean isSpecialPlantMode() {
        return minerModeState.mainMode == 2 && minerModeState.specialMode == 5;
    }

    // ── Cached chain sub-mode helpers ──

    /** Delegates to {@link MinerModeState#isCachedChainMode()}. */
    public boolean isCachedChainMode() {
        return minerModeState.isCachedChainMode();
    }

    /** Returns true for the fuzzy variant of cached chain. */
    public boolean isCachedChainFuzzyMode() {
        return minerModeState.isCachedChainMode() && minerModeState.chainMode == 3;
    }

    /**
     * Attempts to start a cached chain operation using the pre-calculated block list.
     *
     * @return true if the cache was valid and the cached chain was started
     */
    private boolean tryStartCachedChain(Vector3i pos, EntityPlayerMP playerMP) {
        CachedEntry entry = ChainPreCalcCache.get(playerUUID);
        if (entry == null || entry.isEmpty()) return false;

        // Validate: player must still be in the same dimension.
        if (playerMP.dimension != entry.dimension) return false;

        // Validate: the broken block must be of the same type as what was pre-calculated,
        // and within reasonable distance of the pre-calc center.
        World world = playerMP.worldObj;
        if (world == null || !world.blockExists(pos.x, pos.y, pos.z)) return false;
        Block block = world.getBlock(pos.x, pos.y, pos.z);

        if (entry.fuzzyTypeClassName != null) {
            // Fuzzy mode: class-based matching (isAssignableFrom).
            boolean fuzzyMatch = false;
            try {
                Class<?> entryClass = Class.forName(entry.fuzzyTypeClassName);
                Class<?> brokenClass = block.getClass();
                fuzzyMatch = entryClass.isAssignableFrom(brokenClass) || brokenClass.isAssignableFrom(entryClass);
            } catch (ClassNotFoundException ignored) {}
            if (!fuzzyMatch) return false;
        } else {
            // Exact mode (Bandit-style): compare by block ID, ignore meta.
            int blockIdHash = ChainPreCalcCache.computeBlockIdHash(Block.getIdFromBlock(block), playerMP.dimension);
            if (blockIdHash != entry.typeHash) return false;
        }

        int dx = pos.x - entry.centerX;
        int dy = pos.y - entry.centerY;
        int dz = pos.z - entry.centerZ;
        int distSq = dx * dx + dy * dy + dz * dz;
        int bigR = pConfig.bigRadius;
        if (distSq > bigR * bigR) return false;

        // Cache is valid — start the cached chain operation.
        if (operator != null) {
            operator.stopImmediately();
            operator = null;
        }
        this.player = playerMP;
        originPos = pos;
        activeSession = EZMiner.chainStateService.markSessionStart(playerUUID, pos, playerMP.dimension);
        setInOperate(true);
        operator = BaseOperator.createCached(pos, this, entry.positions);
        operator.registry();

        // Clear the cache so it's not accidentally reused for another block type.
        ChainPreCalcCache.remove(playerUUID);
        preCalcEngine.stop(playerMP);
        return true;
    }

    public void tickSpecialMode() {
        if (isSpecialLightGameMode()) {
            if (!isKeyPressed()) return;
            if (isInOperate() || player == null || player.worldObj == null || player.isDead) return;
            lightGameHandler.tick(player);
            return;
        }
        // ── Minesweeper mode ──
        if (isSpecialMinesweeperMode()) {
            if (!isKeyPressed()) return;
            if (isInOperate() || player == null || player.worldObj == null || player.isDead) return;
            minesweeperHandler.tick(player, playerUUID);
            return;
        }
        // ── Sudoku mode ──
        if (isSpecialSudokuMode()) {
            if (!isKeyPressed()) return;
            if (isInOperate() || player == null || player.worldObj == null || player.isDead) return;
            sudokuHandler.tick(player, playerUUID);
            return;
        }
        // ── Virtual prospecting mode ──
        if (isSpecialProspectMode()) {
            if (!isKeyPressed()) return;
            if (isInOperate() || player == null || player.worldObj == null || player.isDead) return;
            prospectHandler.tick(player, playerUUID);
            return;
        }
        // Not in a tickable special mode — do nothing.
        // Cooldown and state are intentionally preserved so that quickly switching
        // to another mode and back cannot bypass the probe interval.
        // They are only cleared in cleanupState() (player disconnect / logout).
    }

    /**
     * Re-sends all previously-flagged mine positions to {@code target}.
     *
     * <p>
     * Called when the player re-presses the chain key in minesweeper mode so that the client's
     * flagged-mine list is repopulated without requiring the server to re-flag the same mines.
     */
    public void resendMinesweeperMarks(EntityPlayerMP target) {
        minesweeperHandler.resendMarks(target);
    }

    public void resendSudokuFills(EntityPlayerMP target) {
        sudokuHandler.resendFills(target);
    }

    public boolean isKeyPressed() {
        return state().keyPressed;
    }

    public boolean isInOperate() {
        return state().runtimeState.inOperate;
    }

    public void setInOperate(boolean inOperate) {
        state().runtimeState.inOperate = inOperate;
    }

    public void updateRuntimeProjection(int chainedCount, long elapsedMs, int queuedCandidates) {
        ChainPlayerState state = state();
        state.runtimeState.inOperate = true;
        state.runtimeState.chainedCount = chainedCount;
        state.runtimeState.elapsedMs = elapsedMs;
        state.runtimeState.queuedCandidates = queuedCandidates;
    }

    public void clearRuntimeProjection() {
        ChainPlayerState state = state();
        state.runtimeState.inOperate = false;
        state.runtimeState.chainedCount = 0;
        state.runtimeState.elapsedMs = 0L;
        state.runtimeState.queuedCandidates = 0;
    }

    public void reportRuntimeError(String errorCode) {
        state().runtimeState.lastErrorCode = errorCode == null ? "" : errorCode;
    }

    private ChainPlayerState state() {
        return EZMiner.chainStateService.getOrCreate(playerUUID);
    }
}
