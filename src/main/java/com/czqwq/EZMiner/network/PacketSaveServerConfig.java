package com.czqwq.EZMiner.network;

import net.minecraft.entity.player.EntityPlayerMP;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.core.Manager;
import com.czqwq.EZMiner.core.MinerConfig;
import com.czqwq.EZMiner.core.PlayerManager;
import com.czqwq.EZMiner.permission.OpPermissionChecker;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * Client → server: save modified server config values.
 *
 * <p>
 * Sent from the OP-only "Server Settings" tab of the EZMiner config GUI.
 * The server validates OP permission before applying any changes.
 */
public class PacketSaveServerConfig implements IMessage {

    public int bigRadius;
    public int blockLimit;
    public int smallRadius;
    public int tunnelWidth;
    public int breakPerTick;
    public int cachedBreakPerTick;
    public boolean dropImmediately;
    public double addExhaustion;
    public boolean dropToPlayer;
    public boolean serverUsePreview;
    public int serverMaxPreviewBigRadius;
    public int serverMaxPreviewBlockLimit;
    public double minesweeperProbeCooldownSeconds;
    public double sudokuProbeCooldownSeconds;
    public double lightGameCooldownSeconds = 5.0;
    public boolean enableCachedChain;
    public int searchWorkerThreads;
    public boolean suppressHodgepodgeWarnings;
    public boolean enableChainChunkLoading;
    public boolean useChunkCachedHarvest;
    public boolean crazyMode;
    public int chainIdleTimeoutSeconds;
    public int chainIdleCountdownSeconds;
    public boolean stopOnUnbreakable;
    public int chainCooldownTicks;
    public int xpDropMode;
    public boolean mergeXPOrbs;
    public int blockSwapRadius;
    public int blockSwapLimit;
    public boolean enableBlockSwapMode;
    public boolean fireBreakEvent;
    public String blacklistExpression;
    // Performance settings — assigned via public fields at the GUI call site instead of
    // growing the positional constructor further (adjacent booleans swap silently).
    public int searchBudgetPerYield;
    public boolean useDualFrontierBfs;
    public boolean usePrimitiveVisitedSet;
    /** Notify neighbouring blocks after chain-mining batches (fixes floating water/sand; default off). */
    public boolean notifyNeighborsOnChainBreak;
    // Stability settings
    public boolean enableChainWatchdog;
    public boolean enableDropFallbackChain;
    public boolean enableMainThreadGuard;
    public boolean enableBudgetDeadline;
    public boolean enableConfigValidation;
    public boolean enableSafeReflection;
    public int chainWatchdogTimeoutTicks;
    // Tool break handoff
    public boolean enableToolBreakHandoff;
    public int toolBreakHandoffTimeoutTicks;
    // Log (tree-felling) settings
    public int logBigRadius;
    public int logBlockLimit;
    public boolean logFuzzyEnabled;
    // Prospecting settings
    public double prospectProbeIntervalSeconds;
    public int prospectMaxScanRadiusChunks;
    // Planting settings
    public int plantRadius;
    public int plantMaxCount;

    public PacketSaveServerConfig() {}

    public PacketSaveServerConfig(int bigRadius, int blockLimit, int smallRadius, int tunnelWidth, int breakPerTick,
        int cachedBreakPerTick, boolean dropImmediately, double addExhaustion, boolean dropToPlayer,
        boolean serverUsePreview, int serverMaxPreviewBigRadius, int serverMaxPreviewBlockLimit,
        double minesweeperProbeCooldownSeconds, double sudokuProbeCooldownSeconds, boolean enableCachedChain,
        int searchWorkerThreads, boolean suppressHodgepodgeWarnings, boolean enableChainChunkLoading,
        boolean useChunkCachedHarvest, boolean crazyMode, int chainIdleTimeoutSeconds, int chainIdleCountdownSeconds,
        boolean stopOnUnbreakable, int chainCooldownTicks, int xpDropMode, boolean mergeXPOrbs, int blockSwapRadius,
        int blockSwapLimit, boolean enableBlockSwapMode, boolean fireBreakEvent) {
        this.bigRadius = bigRadius;
        this.blockLimit = blockLimit;
        this.smallRadius = smallRadius;
        this.tunnelWidth = tunnelWidth;
        this.breakPerTick = breakPerTick;
        this.cachedBreakPerTick = cachedBreakPerTick;
        this.dropImmediately = dropImmediately;
        this.addExhaustion = addExhaustion;
        this.dropToPlayer = dropToPlayer;
        this.serverUsePreview = serverUsePreview;
        this.serverMaxPreviewBigRadius = serverMaxPreviewBigRadius;
        this.serverMaxPreviewBlockLimit = serverMaxPreviewBlockLimit;
        this.minesweeperProbeCooldownSeconds = minesweeperProbeCooldownSeconds;
        this.sudokuProbeCooldownSeconds = sudokuProbeCooldownSeconds;
        this.enableCachedChain = enableCachedChain;
        this.searchWorkerThreads = searchWorkerThreads;
        this.suppressHodgepodgeWarnings = suppressHodgepodgeWarnings;
        this.enableChainChunkLoading = enableChainChunkLoading;
        this.useChunkCachedHarvest = useChunkCachedHarvest;
        this.crazyMode = crazyMode;
        this.chainIdleTimeoutSeconds = chainIdleTimeoutSeconds;
        this.chainIdleCountdownSeconds = chainIdleCountdownSeconds;
        this.stopOnUnbreakable = stopOnUnbreakable;
        this.chainCooldownTicks = chainCooldownTicks;
        this.xpDropMode = xpDropMode;
        this.mergeXPOrbs = mergeXPOrbs;
        this.blockSwapRadius = blockSwapRadius;
        this.blockSwapLimit = blockSwapLimit;
        this.enableBlockSwapMode = enableBlockSwapMode;
        this.fireBreakEvent = fireBreakEvent;
    }

    // Keep the old constructor for binary compatibility (not used but prevents
    // NoSuchMethodError if any external caller was compiled against the old signature).
    public PacketSaveServerConfig(int bigRadius, int blockLimit, int smallRadius, int tunnelWidth, int breakPerTick,
        int cachedBreakPerTick, boolean dropImmediately, double addExhaustion, boolean dropToPlayer,
        boolean serverUsePreview, int serverMaxPreviewBigRadius, int serverMaxPreviewBlockLimit,
        double minesweeperProbeCooldownSeconds, double sudokuProbeCooldownSeconds, boolean enableCachedChain,
        int searchWorkerThreads, boolean suppressHodgepodgeWarnings, boolean enableChainChunkLoading,
        boolean useChunkCachedHarvest, boolean crazyMode, int chainIdleTimeoutSeconds, int chainIdleCountdownSeconds,
        boolean stopOnUnbreakable, int chainCooldownTicks) {
        this(
            bigRadius,
            blockLimit,
            smallRadius,
            tunnelWidth,
            breakPerTick,
            cachedBreakPerTick,
            dropImmediately,
            addExhaustion,
            dropToPlayer,
            serverUsePreview,
            serverMaxPreviewBigRadius,
            serverMaxPreviewBlockLimit,
            minesweeperProbeCooldownSeconds,
            sudokuProbeCooldownSeconds,
            enableCachedChain,
            searchWorkerThreads,
            suppressHodgepodgeWarnings,
            enableChainChunkLoading,
            useChunkCachedHarvest,
            crazyMode,
            chainIdleTimeoutSeconds,
            chainIdleCountdownSeconds,
            stopOnUnbreakable,
            chainCooldownTicks,
            1,
            true,
            8,
            1024,
            false,
            false);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        bigRadius = buf.readInt();
        blockLimit = buf.readInt();
        smallRadius = buf.readInt();
        tunnelWidth = buf.readInt();
        breakPerTick = buf.readInt();
        cachedBreakPerTick = buf.readInt();
        dropImmediately = buf.readBoolean();
        addExhaustion = buf.readDouble();
        dropToPlayer = buf.readBoolean();
        serverUsePreview = buf.readBoolean();
        serverMaxPreviewBigRadius = buf.readInt();
        serverMaxPreviewBlockLimit = buf.readInt();
        minesweeperProbeCooldownSeconds = buf.readDouble();
        sudokuProbeCooldownSeconds = buf.readDouble();
        enableCachedChain = buf.readBoolean();
        searchWorkerThreads = buf.readInt();
        suppressHodgepodgeWarnings = buf.readBoolean();
        enableChainChunkLoading = buf.readBoolean();
        useChunkCachedHarvest = buf.readBoolean();
        crazyMode = buf.readBoolean();
        chainIdleTimeoutSeconds = buf.readInt();
        chainIdleCountdownSeconds = buf.readInt();
        stopOnUnbreakable = buf.readBoolean();
        chainCooldownTicks = buf.readInt();
        xpDropMode = buf.readInt();
        mergeXPOrbs = buf.readBoolean();
        blockSwapRadius = buf.readInt();
        blockSwapLimit = buf.readInt();
        enableBlockSwapMode = buf.readBoolean();
        fireBreakEvent = buf.readBoolean();
        searchBudgetPerYield = buf.readInt();
        useDualFrontierBfs = buf.readBoolean();
        usePrimitiveVisitedSet = buf.readBoolean();
        notifyNeighborsOnChainBreak = buf.readBoolean();
        enableChainWatchdog = buf.readBoolean();
        enableDropFallbackChain = buf.readBoolean();
        enableMainThreadGuard = buf.readBoolean();
        enableBudgetDeadline = buf.readBoolean();
        enableConfigValidation = buf.readBoolean();
        enableSafeReflection = buf.readBoolean();
        chainWatchdogTimeoutTicks = buf.readInt();
        enableToolBreakHandoff = buf.readBoolean();
        toolBreakHandoffTimeoutTicks = buf.readInt();
        logBigRadius = buf.readInt();
        logBlockLimit = buf.readInt();
        logFuzzyEnabled = buf.readBoolean();
        prospectProbeIntervalSeconds = buf.readDouble();
        prospectMaxScanRadiusChunks = buf.readInt();
        plantRadius = buf.readInt();
        plantMaxCount = buf.readInt();
        blacklistExpression = ByteBufUtils.readUTF8String(buf);
        lightGameCooldownSeconds = buf.readDouble();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(bigRadius);
        buf.writeInt(blockLimit);
        buf.writeInt(smallRadius);
        buf.writeInt(tunnelWidth);
        buf.writeInt(breakPerTick);
        buf.writeInt(cachedBreakPerTick);
        buf.writeBoolean(dropImmediately);
        buf.writeDouble(addExhaustion);
        buf.writeBoolean(dropToPlayer);
        buf.writeBoolean(serverUsePreview);
        buf.writeInt(serverMaxPreviewBigRadius);
        buf.writeInt(serverMaxPreviewBlockLimit);
        buf.writeDouble(minesweeperProbeCooldownSeconds);
        buf.writeDouble(sudokuProbeCooldownSeconds);
        buf.writeBoolean(enableCachedChain);
        buf.writeInt(searchWorkerThreads);
        buf.writeBoolean(suppressHodgepodgeWarnings);
        buf.writeBoolean(enableChainChunkLoading);
        buf.writeBoolean(useChunkCachedHarvest);
        buf.writeBoolean(crazyMode);
        buf.writeInt(chainIdleTimeoutSeconds);
        buf.writeInt(chainIdleCountdownSeconds);
        buf.writeBoolean(stopOnUnbreakable);
        buf.writeInt(chainCooldownTicks);
        buf.writeInt(xpDropMode);
        buf.writeBoolean(mergeXPOrbs);
        buf.writeInt(blockSwapRadius);
        buf.writeInt(blockSwapLimit);
        buf.writeBoolean(enableBlockSwapMode);
        buf.writeBoolean(fireBreakEvent);
        buf.writeInt(searchBudgetPerYield);
        buf.writeBoolean(useDualFrontierBfs);
        buf.writeBoolean(usePrimitiveVisitedSet);
        buf.writeBoolean(notifyNeighborsOnChainBreak);
        buf.writeBoolean(enableChainWatchdog);
        buf.writeBoolean(enableDropFallbackChain);
        buf.writeBoolean(enableMainThreadGuard);
        buf.writeBoolean(enableBudgetDeadline);
        buf.writeBoolean(enableConfigValidation);
        buf.writeBoolean(enableSafeReflection);
        buf.writeInt(chainWatchdogTimeoutTicks);
        buf.writeBoolean(enableToolBreakHandoff);
        buf.writeInt(toolBreakHandoffTimeoutTicks);
        buf.writeInt(logBigRadius);
        buf.writeInt(logBlockLimit);
        buf.writeBoolean(logFuzzyEnabled);
        buf.writeDouble(prospectProbeIntervalSeconds);
        buf.writeInt(prospectMaxScanRadiusChunks);
        buf.writeInt(plantRadius);
        buf.writeInt(plantMaxCount);
        ByteBufUtils.writeUTF8String(buf, blacklistExpression == null ? "" : blacklistExpression);
        buf.writeDouble(lightGameCooldownSeconds);
    }

    public static class Handler implements IMessageHandler<PacketSaveServerConfig, IMessage> {

        @Override
        public IMessage onMessage(PacketSaveServerConfig msg, MessageContext ctx) {
            if (!ctx.side.isServer()) return null;
            EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (!OpPermissionChecker.isOp(player)) return null;

            // Clamp values to safe ranges before applying
            Config.bigRadius = Math.max(0, msg.bigRadius);
            Config.blockLimit = Math.max(0, msg.blockLimit);
            Config.smallRadius = Math.max(0, msg.smallRadius);
            Config.tunnelWidth = Math.max(0, msg.tunnelWidth);
            Config.breakPerTick = Math.max(1, Math.min(512, msg.breakPerTick));
            Config.cachedBreakPerTick = Math.max(1, Math.min(1024, msg.cachedBreakPerTick));
            Config.dropImmediately = msg.dropImmediately;
            // Reject NaN/±Inf and clamp: an unvalidated NaN makes
            // FoodStats.foodExhaustionLevel NaN forever (no player ever loses hunger), and
            // the corrupt value persists because Double.parseDouble("NaN") succeeds.
            Config.addExhaustion = Config.clampAddExhaustion(msg.addExhaustion);
            Config.dropToPlayer = msg.dropToPlayer;
            Config.serverUsePreview = msg.serverUsePreview;
            Config.serverMaxPreviewBigRadius = Math.max(0, msg.serverMaxPreviewBigRadius);
            Config.serverMaxPreviewBlockLimit = Math.max(0, msg.serverMaxPreviewBlockLimit);
            // 0 = cooldown disabled (the assistant then probes once per server tick).
            Config.minesweeperProbeCooldownSeconds = Math.max(0.0, msg.minesweeperProbeCooldownSeconds);
            Config.sudokuProbeCooldownSeconds = Math.max(0.0, msg.sudokuProbeCooldownSeconds);
            Config.lightGameCooldownSeconds = Config.clampLightGameCooldown(msg.lightGameCooldownSeconds);
            Config.enableCachedChain = msg.enableCachedChain;
            Config.searchWorkerThreads = Math.max(0, Math.min(8, msg.searchWorkerThreads));
            Config.suppressHodgepodgeWarnings = msg.suppressHodgepodgeWarnings;
            Config.enableChainChunkLoading = msg.enableChainChunkLoading;
            Config.useChunkCachedHarvest = msg.useChunkCachedHarvest;
            Config.notifyNeighborsOnChainBreak = msg.notifyNeighborsOnChainBreak;
            Config.crazyMode = msg.crazyMode;
            Config.chainIdleTimeoutSeconds = msg.chainIdleTimeoutSeconds <= 0 ? -1
                : Math.max(1, msg.chainIdleTimeoutSeconds);
            Config.chainIdleCountdownSeconds = msg.chainIdleCountdownSeconds <= 0 ? -1
                : Math.max(1, msg.chainIdleCountdownSeconds);
            Config.stopOnUnbreakable = msg.stopOnUnbreakable;
            Config.chainCooldownTicks = Math.max(0, msg.chainCooldownTicks);
            Config.xpDropMode = Math.max(0, Math.min(1, msg.xpDropMode));
            Config.mergeXPOrbs = msg.mergeXPOrbs;
            Config.blockSwapRadius = Math.max(0, msg.blockSwapRadius);
            Config.blockSwapLimit = Math.max(0, msg.blockSwapLimit);
            Config.enableBlockSwapMode = msg.enableBlockSwapMode;
            Config.fireBreakEvent = msg.fireBreakEvent;
            Config.searchBudgetPerYield = Math.max(0, Math.min(4096, msg.searchBudgetPerYield));
            Config.useDualFrontierBfs = msg.useDualFrontierBfs;
            Config.usePrimitiveVisitedSet = msg.usePrimitiveVisitedSet;
            Config.enableChainWatchdog = msg.enableChainWatchdog;
            Config.enableDropFallbackChain = msg.enableDropFallbackChain;
            Config.enableMainThreadGuard = msg.enableMainThreadGuard;
            Config.enableBudgetDeadline = msg.enableBudgetDeadline;
            Config.enableConfigValidation = msg.enableConfigValidation;
            Config.enableSafeReflection = msg.enableSafeReflection;
            Config.chainWatchdogTimeoutTicks = Math.max(20, Math.min(1200, msg.chainWatchdogTimeoutTicks));
            Config.enableToolBreakHandoff = msg.enableToolBreakHandoff;
            Config.toolBreakHandoffTimeoutTicks = Math.max(1, Math.min(40, msg.toolBreakHandoffTimeoutTicks));
            Config.logBigRadius = Math.max(8, msg.logBigRadius);
            Config.logBlockLimit = Math.max(8, msg.logBlockLimit);
            Config.logFuzzyEnabled = msg.logFuzzyEnabled;
            Config.prospectProbeIntervalSeconds = Math.max(0.1, msg.prospectProbeIntervalSeconds);
            Config.prospectMaxScanRadiusChunks = Math.max(1, Math.min(7, msg.prospectMaxScanRadiusChunks));
            // Clamp to the same ranges as loadServerOnlyInternal (Config.java:840-863) and
            // applyServerRuntimeConfig: 1..12 / 1..256. The save path used to accept
            // 1..64 / 1..1024, so the OP's session diverged from every other client.
            Config.plantRadius = Math.max(1, Math.min(12, msg.plantRadius));
            Config.plantMaxCount = Math.max(1, Math.min(256, msg.plantMaxCount));
            Config.blacklistExpression = msg.blacklistExpression == null ? "" : msg.blacklistExpression.trim();

            // Persist to disk
            Config.saveServerConfig();

            // Push updated limits to all online players
            if (PlayerManager.instance != null) {
                for (Manager mgr : PlayerManager.instance.managers.values()) {
                    mgr.pConfig.updateFrom(new MinerConfig());
                    EZMiner.network.network.sendTo(new PacketMinerConfig(mgr.pConfig), mgr.player);
                    EZMiner.network.network.sendTo(PacketServerConfig.buildForPlayer(mgr.player), mgr.player);
                    EZMiner.network.network.sendTo(new PacketReloadClientConfig(), mgr.player);
                }
            }
            EZMiner.LOG.info("EZMiner server config saved via GUI by {}.", player.getDisplayName());
            return null;
        }
    }
}
