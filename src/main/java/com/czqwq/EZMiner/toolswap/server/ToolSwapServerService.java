package com.czqwq.EZMiner.toolswap.server;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;

/** Owns the physical borrow ledgers on the server thread. */
public final class ToolSwapServerService {

    private static final Map<EntityPlayerMP, ToolSwapServerLedger> LEDGERS = new IdentityHashMap<>();

    private ToolSwapServerService() {}

    public static boolean canBorrow(EntityPlayerMP player) {
        ToolSwapServerLedger ledger = LEDGERS.get(player);
        return ledger == null || !ledger.isRestorePending();
    }

    public static void borrow(EntityPlayerMP player, ToolSwapInventoryPort inventory, int hotbarSlot, int sourceSlot) {
        LEDGERS.computeIfAbsent(player, ignored -> new ToolSwapServerLedger())
            .borrow(inventory, hotbarSlot, sourceSlot);
    }

    public static void restore(EntityPlayerMP player) {
        ToolSwapServerLedger ledger = LEDGERS.get(player);
        if (ledger == null) return;
        ledger.requestRestore();
        if (restoreIfReady(player, ledger)) LEDGERS.remove(player);
    }

    public static void retryRestores() {
        if (LEDGERS.isEmpty()) return;
        Iterator<Map.Entry<EntityPlayerMP, ToolSwapServerLedger>> pending = LEDGERS.entrySet()
            .iterator();
        while (pending.hasNext()) {
            Map.Entry<EntityPlayerMP, ToolSwapServerLedger> entry = pending.next();
            ToolSwapServerLedger ledger = entry.getValue();
            if (ledger.isRestorePending() && restoreIfReady(entry.getKey(), ledger)) pending.remove();
        }
    }

    private static boolean restoreIfReady(EntityPlayerMP player, ToolSwapServerLedger ledger) {
        MinecraftToolSwapInventoryPort inventory = new MinecraftToolSwapInventoryPort(player);
        if (!inventory.isPlayerAlive() || !inventory.hasPersonalInventoryWindow0()
            || !inventory.isCursorEmpty()
            || player.isUsingItem()) return false;
        if (ledger.restore(inventory, null)) inventory.syncInventoryDifference();
        return true;
    }

    /** Restores the saved layout before vanilla writes the departing player's inventory. */
    public static void onLogout(EntityPlayerMP player) {
        ToolSwapServerLedger ledger = LEDGERS.remove(player);
        if (ledger != null && ledger.restore(new MinecraftToolSwapInventoryPort(player), null)) {
            player.inventory.markDirty();
        }
    }

    public static void onRespawn(EntityPlayerMP original, EntityPlayerMP replacement) {
        ToolSwapServerLedger ledger = LEDGERS.remove(original);
        if (ledger == null) return;
        MinecraftToolSwapInventoryPort inventory = new MinecraftToolSwapInventoryPort(replacement);
        if (ledger.restore(inventory, original.inventory.mainInventory.clone())) inventory.syncInventoryDifference();
    }

    /** The server can save before logging the players out during shutdown. */
    public static void onServerStopping() {
        for (EntityPlayerMP player : LEDGERS.keySet()
            .toArray(new EntityPlayerMP[0])) {
            onLogout(player);
        }
    }
}
