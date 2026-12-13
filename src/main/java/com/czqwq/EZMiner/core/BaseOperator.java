package com.czqwq.EZMiner.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import org.joml.Vector3i;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.chain.execution.BlockHarvestActionExecutor;
import com.czqwq.EZMiner.chain.execution.ChainActionExecutor;
import com.czqwq.EZMiner.chain.execution.ChainExecutionErrorReporter;
import com.czqwq.EZMiner.chain.execution.ChainExecutor;
import com.czqwq.EZMiner.chain.execution.ChainHarvestExhaustionStrategy;
import com.czqwq.EZMiner.chain.execution.ChunkBlockWriteHelper;
import com.czqwq.EZMiner.chain.execution.ChunkCachedHarvester;
import com.czqwq.EZMiner.chain.execution.ChunkPreloader;
import com.czqwq.EZMiner.chain.execution.CooldownTracker;
import com.czqwq.EZMiner.chain.execution.CropHarvestActionExecutor;
import com.czqwq.EZMiner.chain.execution.VisualProspectingBridge;
import com.czqwq.EZMiner.chain.network.PacketChainStateSync;
import com.czqwq.EZMiner.chain.planning.CachedPositionsPlanningTask;
import com.czqwq.EZMiner.chain.planning.ChainPlanningTask;
import com.czqwq.EZMiner.chain.watchdog.ChainWatchdog;
import com.czqwq.EZMiner.compat.GT5ToolCompat;
import com.czqwq.EZMiner.compat.NaturaSaguaroCompat;
import com.czqwq.EZMiner.compat.WitcheryVampireBridge;
import com.czqwq.EZMiner.core.crop.CropAdapterRegistry;
import com.czqwq.EZMiner.network.PacketToolBreakHandoff;
import com.czqwq.EZMiner.toolswap.ToolSwapTarget;
import com.czqwq.EZMiner.toolswap.server.ToolSwapServerService;
import com.czqwq.EZMiner.utils.MessageUtils;
import com.czqwq.EZMiner.utils.TimeFormatUtils;
import com.czqwq.EZMiner.utils.ToolHarvestEligibility;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Server-side chain operator. Dequeues block positions and harvests them
 * within the configured candidate budget per server tick.
 */
public class BaseOperator {

    public final EntityPlayerMP playerMP;
    public final Manager manager;
    public ChainPlanningTask planningTask;
    public final LinkedBlockingQueue<Vector3i> canBreakPositions = new LinkedBlockingQueue<>();

    private long startTime;
    private int operatorCount = 0;
    private boolean stopRequested = false;
    private static long nextHandoffId;
    private long toolBreakHandoffId;
    private int toolBreakHandoffTick;
    /** Timestamp of the most recent successful block harvest. Initialized to startTime in registry(). */
    private long lastHarvestedTime = 0;
    /**
     * When non-zero, a 5-second auto-cancel countdown is active and this field holds the
     * millisecond timestamp when the countdown began. Reset to 0 when a block is harvested.
     */
    private long countdownStartTime = 0;
    /** Last countdown second that was announced to the player (1-5). */
    private int lastCountdownSecond = -1;
    /**
     * Tracks chunk coords (encoded as a single long) for which VP ore-vein
     * discovery has already been triggered this operation. Multiple ore blocks
     * in the same 16×16 chunk belong to the same vein; querying VP once per
     * chunk is sufficient and avoids redundant network packets in multiplayer.
     */
    private final Set<Long> vpNotifiedChunks = new HashSet<>();
    private final BlockHarvestActionExecutor harvestActionExecutor = new BlockHarvestActionExecutor();
    private final ChainActionExecutor cropHarvestActionExecutor = new CropHarvestActionExecutor();
    private final ChainExecutor chainExecutor = new ChainExecutor(harvestActionExecutor);
    private final ChainHarvestExhaustionStrategy exhaustionStrategy = new ChainHarvestExhaustionStrategy();
    private final VisualProspectingBridge vpBridge = new VisualProspectingBridge();
    /** Incremental chunk pre-loader for chain/blast modes when chunk loading is enabled. */
    private final ChunkPreloader chunkPreloader = new ChunkPreloader();

    public BaseOperator(Vector3i pos, Manager manager) {
        this.playerMP = manager.player;
        this.manager = manager;
        this.planningTask = EZMiner.chainPlanningRuntimeFactory
            .createTaskForMode(manager.minerModeState, pos, canBreakPositions, playerMP, manager.pConfig);
    }

    /** Factory using pre-calculated positions instead of a background founder. */
    public static BaseOperator createCached(Vector3i origin, Manager manager, List<Vector3i> positions) {
        BaseOperator op = new BaseOperator(origin, manager);
        // Replace the founder-based planning task with a lazy cache-feeding task.
        op.planningTask.interrupt(); // stop the default founder that was created in constructor
        op.canBreakPositions.clear();
        op.planningTask = new CachedPositionsPlanningTask(positions);
        return op;
    }

    @SubscribeEvent
    public void operatorTask(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        // Guard: stop if chain key released OR player is no longer online/alive
        if (!manager.isKeyPressed() || !isPlayerOnline()) {
            unRegistry();
            return;
        }

        // For cached tasks, feed positions on-demand instead of preloading the
        // entire list into the queue. This keeps memory pressure low and allows
        // cancellation to take effect within one tick.
        // Crazy mode: ignore per-tick limit with a 4096 safety cap to prevent freezes
        final int perTick;
        if (Config.crazyMode) {
            perTick = 4096;
        } else {
            perTick = planningTask instanceof CachedPositionsPlanningTask ? Config.cachedBreakPerTick
                : Config.breakPerTick;
        }

        if (planningTask instanceof CachedPositionsPlanningTask) {
            CachedPositionsPlanningTask cached = (CachedPositionsPlanningTask) planningTask;
            cached.fillBatch(canBreakPositions, perTick);
        }

        // ── Chunk preloading (server thread) ──
        // Loads 1 chunk/tick from disk only — never triggers terrain generation.
        // The founder runs before operatorTask (pre-tick), so chunks loaded here
        // become available on the NEXT tick for the founder to scan.
        if (Config.enableChainChunkLoading && !(planningTask instanceof CachedPositionsPlanningTask)) {
            chunkPreloader.tick();
        }

        // ── Always sync runtime to client, even when idle (so the timer keeps ticking) ──
        long now = System.currentTimeMillis();
        long elapsedMs = now - startTime;
        manager.updateRuntimeProjection(operatorCount, elapsedMs, canBreakPositions.size());
        EZMiner.network.network
            .sendTo(new PacketChainStateSync(manager.activeSession, operatorCount, elapsedMs, true), playerMP);

        // ── Idle timeout: auto-cancel when stuck at chunk boundary with no new blocks ──
        if (operatorCount > 0 && Config.chainIdleTimeoutSeconds >= 0 && Config.chainIdleCountdownSeconds >= 0) {
            long idleMs = now - lastHarvestedTime;
            if (idleMs > Config.chainIdleTimeoutSeconds * 1000L) {
                if (countdownStartTime == 0) {
                    countdownStartTime = now;
                    lastCountdownSecond = -1;
                }
                int countdownSec = Config.chainIdleCountdownSeconds - (int) ((now - countdownStartTime) / 1000);
                if (countdownSec <= 0) {
                    int totalTimeout = Config.chainIdleTimeoutSeconds + Config.chainIdleCountdownSeconds;
                    MessageUtils.serverSendPlayerMessage(
                        new ChatComponentTranslation("ezminer.message.chain.idle_cancel", totalTimeout),
                        manager.playerUUID);
                    unRegistry();
                    return;
                }
                if (countdownSec != lastCountdownSecond && countdownSec <= Config.chainIdleCountdownSeconds) {
                    lastCountdownSecond = countdownSec;
                    MessageUtils.serverSendPlayerMessage(
                        new ChatComponentTranslation("ezminer.message.chain.idle_countdown", countdownSec),
                        manager.playerUUID);
                }
            }
        }

        // ── Tick-based watchdog: force-cancel stuck chains regardless of wall-clock time ──
        if (Config.enableChainWatchdog && ChainWatchdog.hasTimedOut(manager.playerUUID)) {
            MessageUtils.serverSendPlayerMessage(
                new ChatComponentTranslation("ezminer.message.chain.watchdog_timeout"),
                manager.playerUUID);
            unRegistry();
            return;
        }

        if (canBreakPositions.isEmpty()) {
            if (planningTask.isStopped()) unRegistry();
            return;
        }

        // One progress write per active tick also covers a pending tool handoff.
        ChainWatchdog.recordProgress(manager.playerUUID);
        stopRequested = false;
        int before = operatorCount;
        if (manager.isSpecialCropMode()) {
            chainExecutor.executeBatch(canBreakPositions, perTick, this::canHarvestNext, this::processCrop);
        } else {
            processBlockBatch(perTick);
        }
        if (operatorCount != before) {
            lastHarvestedTime = System.currentTimeMillis();
            countdownStartTime = 0;
            lastCountdownSecond = -1;
        }
        if (stopRequested) {
            unRegistry();
            return;
        }

        if (planningTask.isStopped() && canBreakPositions.isEmpty()) unRegistry();
    }

    private boolean isPlayerOnline() {
        return playerMP != null && !playerMP.isDead
            && playerMP.worldObj != null
            && (manager.activeSession == null || playerMP.dimension == manager.activeSession.dimensionId);
    }

    /** Called before removing the queue head so a handoff can resume at the same block. */
    private boolean canHarvestNext(Vector3i next) {
        if (!manager.isKeyPressed() || !isPlayerOnline()
            || playerMP.getFoodStats()
                .getFoodLevel() <= 0) {
            stopRequested = true;
            return false;
        }
        if (playerMP.capabilities.isCreativeMode) {
            toolBreakHandoffId = 0;
            return true;
        }

        ItemStack held = playerMP.getCurrentEquippedItem();
        ItemStack tool = activeMiningTool(held);
        if (toolBreakHandoffId == 0
            && (held == null || (!GT5ToolCompat.isGTTool(tool) && ToolHarvestEligibility.hasDurabilityReserve(tool)))) {
            return true;
        }

        ToolSwapTarget target = ToolSwapTarget.find(playerMP.worldObj, next.x, next.y, next.z);
        if (target == null || (toolBreakHandoffId != 0 && isUsableReplacement(tool, target))) {
            toolBreakHandoffId = 0;
            return true;
        }
        if (toolBreakHandoffId == 0 && GT5ToolCompat.isGTTool(tool)
            && ToolHarvestEligibility.hasDurabilityReserve(tool)
            && target.canSurvive(tool, playerMP.worldObj)) {
            return true;
        }

        if (!Config.enableToolBreakHandoff || (toolBreakHandoffId != 0 && handoffTimedOut())) {
            stopRequested = true;
        } else if (toolBreakHandoffId == 0) {
            toolBreakHandoffId = ++nextHandoffId;
            toolBreakHandoffTick = getServerTick();
            EZMiner.network.network
                .sendTo(new PacketToolBreakHandoff(toolBreakHandoffId, playerMP.dimension), playerMP);
        }
        return false;
    }

    /** A handoff reply applies only to the current operator and pending block. */
    public ToolSwapTarget getToolHandoffTarget(long handoffId) {
        if (handoffId == 0 || toolBreakHandoffId != handoffId
            || !Config.enableToolBreakHandoff
            || handoffTimedOut()
            || !manager.isKeyPressed()
            || !isPlayerOnline()) return null;
        Vector3i next = canBreakPositions.peek();
        if (next == null) return null;
        ToolSwapTarget target = ToolSwapTarget.find(playerMP.worldObj, next.x, next.y, next.z);
        ItemStack tool = activeMiningTool(playerMP.getCurrentEquippedItem());
        return target == null || isUsableReplacement(tool, target) ? null : target;
    }

    private static ItemStack activeMiningTool(ItemStack held) {
        if (!GT5ToolCompat.isGTToolbox(held)) return held;
        return GT5ToolCompat.getToolboxTool(held, GT5ToolCompat.getSelectedToolboxSlot(held));
    }

    private boolean isUsableReplacement(ItemStack tool, ToolSwapTarget target) {
        return ToolHarvestEligibility.isEligible(tool, target.block(), target.meta())
            && target.canSurvive(tool, playerMP.worldObj);
    }

    private boolean handoffTimedOut() {
        return getServerTick() - toolBreakHandoffTick > Config.toolBreakHandoffTimeoutTicks;
    }

    private static int getServerTick() {
        return FMLCommonHandler.instance()
            .getMinecraftServerInstance()
            .getTickCounter();
    }

    public void registry() {
        startTime = System.currentTimeMillis();
        lastHarvestedTime = startTime;
        countdownStartTime = 0;
        lastCountdownSecond = -1;
        toolBreakHandoffId = 0;
        // The watchdog is deliberately NOT armed here. Arming at chain start made the 100-tick
        // (5 s) default fire while a large-radius search was still legitimately running, because
        // the check sits before the empty-queue early return below. It is armed by the first
        // harvest / first enqueued candidates instead (ChainWatchdog.markChainStarted javadoc).
        ChainWatchdog.remove(manager.playerUUID);
        // Init chunk preloader (no chunks loaded yet — loading happens in tick())
        if (Config.enableChainChunkLoading && manager.originPos != null) {
            chunkPreloader.init(playerMP.worldObj, manager.originPos, manager.pConfig.bigRadius);
        }
        planningTask.schedule();
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    public void unRegistry() {
        // Record cooldown timestamp when the chain completes (not on emergency stop).
        // Creative players are handled inside CooldownTracker.recordUse.
        if (operatorCount > 0) {
            CooldownTracker.recordUse(playerMP);
        }
        long ms = System.currentTimeMillis() - startTime;
        if (manager.pConfig.useChainDoneMessage) {
            MessageUtils.serverSendPlayerMessage(
                new ChatComponentTranslation(
                    "ezminer.message.chain.done",
                    operatorCount,
                    TimeFormatUtils.formatElapsedServer(ms)),
                manager.playerUUID);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        planningTask.interrupt();
        cleanupOperatorState();
        // Server-authoritative restore of borrowed hotbar items after the chain ends.
        ToolSwapServerService.restore(playerMP);
        if (playerMP != null && !playerMP.isDead) {
            EZMiner.network.network.sendTo(new PacketChainStateSync(null, 0, 0L, false), playerMP);
        }
    }

    /** Emergency stop on player logout — no chat messages or drop delivery. */
    public void stopImmediately() {
        planningTask.interrupt();
        canBreakPositions.clear();
        try {
            FMLCommonHandler.instance()
                .bus()
                .unregister(this);
        } catch (Exception ignored) {}
        cleanupOperatorState(); // also removes watchdog tracking
        ToolSwapServerService.restore(playerMP);
    }

    private void cleanupOperatorState() {
        toolBreakHandoffId = 0;
        manager.clearRuntimeProjection();
        chunkPreloader.reset();
        EZMiner.chainStateService.markSessionStop(manager.playerUUID);
        manager.activeSession = null;
        ChainWatchdog.remove(manager.playerUUID);
    }

    private boolean processCrop(Vector3i pos) {
        try {
            if (!playerMP.worldObj.blockExists(pos.x, pos.y, pos.z)
                || !CropAdapterRegistry.isMatureCrop(playerMP.worldObj, pos.x, pos.y, pos.z)) return true;
            // Stop-on-unbreakable: if the player's tool cannot harvest this block,
            // cancel the entire chain immediately instead of silently skipping it.
            if (Config.stopOnUnbreakable && playerMP.worldObj != null) {
                Block block = playerMP.worldObj.getBlock(pos.x, pos.y, pos.z);
                if (block != null && !block.isAir(playerMP.worldObj, pos.x, pos.y, pos.z)) {
                    int meta = playerMP.worldObj.getBlockMetadata(pos.x, pos.y, pos.z);
                    if (!block.canHarvestBlock(playerMP, meta)
                        && !WitcheryVampireBridge.canHarvestWithBareHands(playerMP)) {
                        stopRequested = true;
                        return false;
                    }
                }
            }
            if (exhaustionStrategy.harvestWithConfiguredExhaustion(
                playerMP,
                pos,
                (float) manager.pConfig.addExhaustion,
                cropHarvestActionExecutor)) operatorCount++;
        } catch (Exception e) {
            manager.reportRuntimeError("harvest_error");
            ChainExecutionErrorReporter.reportHarvestError(manager, pos, e);
        }
        return true;
    }

    private void processBlockBatch(int perTick) {
        net.minecraft.world.World world = playerMP.worldObj;
        net.minecraft.util.FoodStats food = playerMP.getFoodStats();
        float exhaustionBefore = exhaustionStrategy.getExhaustion(food);
        int before = operatorCount;
        List<ChunkBlockWriteHelper.RemovedBlock> removed = Config.notifyNeighborsOnChainBreak
            ? new ArrayList<>(Math.min(perTick, 128))
            : null;
        ChunkCachedHarvester cursor = new ChunkCachedHarvester();
        try {
            // Budget attempts, including air, cancellations and exceptions. Check handoff before polling.
            chainExecutor.executeBatch(canBreakPositions, perTick, this::canHarvestNext, pos -> {
                try {
                    Block block = harvestActionExecutor
                        .harvest(pos, playerMP, cursor, removed, Config.stopOnUnbreakable);
                    if (block == null) {
                        stopRequested = harvestActionExecutor.wasToolRejected();
                        return !stopRequested;
                    }
                    operatorCount++;
                    vpBridge.notifyOreDiscovery(playerMP, pos, block, vpNotifiedChunks);
                    if (NaturaSaguaroCompat.isSaguaroBlock(block)) {
                        NaturaSaguaroCompat.cascadeUnsupportedNeighbors(world, pos.x, pos.y, pos.z, canBreakPositions);
                    }
                } catch (Exception e) {
                    manager.reportRuntimeError("harvest_error");
                    ChainExecutionErrorReporter.reportHarvestError(manager, pos, e);
                }
                return true;
            });
        } finally {
            exhaustionStrategy.applyBatch(
                food,
                exhaustionBefore,
                operatorCount - before,
                (float) manager.pConfig.addExhaustion,
                playerMP.capabilities.isCreativeMode);
            ChunkBlockWriteHelper.notifyBatchNeighborChange(world, removed);
        }
    }
}
