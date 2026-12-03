package com.czqwq.EZMiner.chain.execution;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.chain.network.PacketChainStateSync;

/** Per-player Game of Light assistant. Called by Manager only while the chain key is held. */
public final class LightGameModeHandler {

    private static final long BOARD_SCAN_INTERVAL_MS = 500L;
    private final LootGamesLightGameBridge bridge = new LootGamesLightGameBridge();
    private TileEntity board;
    private long nextScanAtMs;
    private long nextSolveAtMs;
    private long nextSyncAtMs;

    public void tick(EntityPlayerMP player) {
        if (player.worldObj.isRemote) return;
        long now = System.currentTimeMillis();
        if (now >= nextSyncAtMs) syncCooldown(player, now);
        if (now >= nextScanAtMs) {
            board = bridge.findNearestBoard(player);
            nextScanAtMs = now + BOARD_SCAN_INTERVAL_MS;
        }
        if (!bridge.isLiveBoard(player, board)) {
            board = null;
            return;
        }
        if (bridge.solveRound(player, board, now >= nextSolveAtMs)) {
            nextSolveAtMs = now + (long) (Config.clampLightGameCooldown(Config.lightGameCooldownSeconds) * 1000.0);
            syncCooldown(player, now);
        }
    }

    private void syncCooldown(EntityPlayerMP player, long now) {
        PacketChainStateSync packet = new PacketChainStateSync(null, 0, 0L, false);
        packet.lightGameCooldownMs = Math.max(0L, nextSolveAtMs - now);
        EZMiner.network.network.sendTo(packet, player);
        nextSyncAtMs = now + 1000L;
    }

    /** Lifecycle cleanup; merely releasing the key or switching modes retains the cooldown. */
    public void reset() {
        board = null;
        nextScanAtMs = 0L;
        nextSolveAtMs = 0L;
        nextSyncAtMs = 0L;
    }
}
