package com.czqwq.EZMiner.chain.lifecycle;

import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;

import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.chain.execution.CooldownTracker;
import com.czqwq.EZMiner.core.Manager;
import com.czqwq.EZMiner.toolswap.server.ToolSwapServerService;

/**
 * Central lifecycle coordinator for chain runtime cleanup.
 */
public class ChainLifecycleService {

    public void onPlayerLogin(EntityPlayerMP player) {
        EZMiner.chainStateService.onPlayerLogin(player);
    }

    public void onPlayerLogout(EntityPlayerMP player, Map<UUID, Manager> managers) {
        ToolSwapServerService.onLogout(player);
        UUID playerUUID = player.getUniqueID();
        EZMiner.chainStateService.onPlayerLogout(playerUUID);
        CooldownTracker.clear(playerUUID);
        Manager mgr = managers.remove(playerUUID);
        if (mgr != null) {
            stopRuntime(mgr);
            mgr.unRegistry();
        }
    }

    /**
     * Handles a respawn: cleans the chain runtime, then re-binds the surviving manager to the new
     * player entity instance.
     *
     * <p>
     * Vanilla's {@code ServerConfigurationManager.respawnPlayer} creates a new
     * {@code EntityPlayerMP} and marks the old one dead. The manager is keyed by UUID and is not
     * re-created on respawn, so it must be re-bound here — otherwise its
     * {@code Manager.tickSpecialMode()} keeps seeing the dead entity and every special-mode
     * assistant (minesweeper, sudoku, prospect, planting) stops working for the rest of the
     * session while the client HUD still reports "ready".
     * </p>
     */
    public void onPlayerRespawn(EntityPlayerMP player, Map<UUID, Manager> managers) {
        UUID playerUUID = player.getUniqueID();
        EZMiner.chainStateService.onPlayerRespawn(playerUUID);
        Manager mgr = managers.get(playerUUID);
        if (mgr != null) {
            if (mgr.player != player) ToolSwapServerService.onRespawn(mgr.player, player);
            stopRuntime(mgr);
            mgr.rebindPlayer(player);
        }
    }

    public void onPlayerDimensionChanged(EntityPlayerMP player, Map<UUID, Manager> managers) {
        UUID playerUUID = player.getUniqueID();
        EZMiner.chainStateService.onPlayerDimensionChanged(playerUUID);
        cleanupManagerRuntime(playerUUID, managers);
        ToolSwapServerService.restore(player);
    }

    public void onWorldUnload(Map<UUID, Manager> managers) {
        EZMiner.chainStateService.onWorldUnload();
        for (Manager mgr : managers.values()) {
            // The world is going away: do not spawn into it, and do not destroy what is
            // collected — the manager survives the unload, so the next key-release flush can
            // still deliver it once the world is available again.
            stopRuntime(mgr, false);
        }
    }

    public void cleanupManagerRuntime(UUID playerUUID, Map<UUID, Manager> managers) {
        Manager mgr = managers.get(playerUUID);
        if (mgr == null) return;
        stopRuntime(mgr);
    }

    private void stopRuntime(Manager mgr) {
        stopRuntime(mgr, true);
    }

    /**
     * Stops the operator and cleans up per-chain runtime state.
     *
     * <p>
     * <strong>Drop/XP safety:</strong> with the default {@code dropImmediately=false} and
     * {@code xpDropMode=1} the whole chain's items and XP live in the manager's drop collector
     * and {@code XPDropHandler} until the key is released. The old code called
     * {@code cleanupState()}/{@code clearDrops()} straight away, so logging out, respawning or
     * changing dimension <em>destroyed</em> them with nothing spawned.
     * {@link Manager#flushDrops()} — which already carries the respawn → world-spawn fallback
     * chain — now runs first.
     * </p>
     *
     * @param cleanupRuntime when {@code true} the collector/XP are discarded after the flush
     *                       and the chain runtime state is reset. When {@code false} only the
     *                       operator is stopped and the collector is left intact for a later
     *                       flush (world unload).
     */
    private void stopRuntime(Manager mgr, boolean cleanupRuntime) {
        if (mgr.operator != null) {
            mgr.operator.stopImmediately();
            mgr.operator = null;
        }
        if (!cleanupRuntime) return;
        if (mgr.canFlushDrops()) {
            // Deliver pending items + XP before the collector is cleared.
            mgr.flushDrops();
        }
        mgr.cleanupState();
        mgr.clearDrops();
    }
}
