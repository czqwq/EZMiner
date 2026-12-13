package com.czqwq.EZMiner.toolswap.server;

import java.util.ArrayDeque;

import net.minecraft.item.ItemStack;

import com.czqwq.EZMiner.EZMiner;
import com.github.bsideup.jabel.Desugar;

/** Server-thread record of physical borrows, restored in reverse order. */
final class ToolSwapServerLedger {

    private final ArrayDeque<SwapRecord> records = new ArrayDeque<>();
    private boolean restorePending;

    void borrow(ToolSwapInventoryPort inventory, int hotbarSlot, int sourceSlot) {
        SwapRecord record = new SwapRecord(
            hotbarSlot,
            sourceSlot,
            inventory.readInventorySlot(hotbarSlot),
            inventory.readInventorySlot(sourceSlot));
        inventory.swapInventorySlotsAtomically(hotbarSlot, sourceSlot);
        records.addLast(record);
    }

    boolean isRestorePending() {
        return restorePending;
    }

    void requestRestore() {
        restorePending = true;
    }

    /**
     * Returns whether any slots moved. After respawn, the original inventory supplies stack identity and the new
     * inventory must still contain the corresponding copies. Ordinary restores check the live stacks directly.
     */
    boolean restore(ToolSwapInventoryPort inventory, ItemStack[] originalSlots) {
        boolean[] conflicted = new boolean[36];
        boolean changed = false;
        while (!records.isEmpty()) {
            SwapRecord record = records.removeLast();
            int hotbar = record.hotbarSlot();
            int source = record.sourceSlot();
            if (conflicted[hotbar] || conflicted[source]
                || !matches(inventory, originalSlots, hotbar, record.tool())
                || !matches(inventory, originalSlots, source, record.displaced())) {
                // Older swaps that depend on a conflicted slot cannot be reversed independently.
                conflicted[hotbar] = true;
                conflicted[source] = true;
                EZMiner.LOG.debug("[ToolSwap] Inventory changed before restore of slots {} and {}", hotbar, source);
                continue;
            }
            inventory.swapInventorySlotsAtomically(hotbar, source);
            if (originalSlots != null) {
                ItemStack previous = originalSlots[hotbar];
                originalSlots[hotbar] = originalSlots[source];
                originalSlots[source] = previous;
            }
            changed = true;
        }
        return changed;
    }

    private static boolean matches(ToolSwapInventoryPort inventory, ItemStack[] originalSlots, int slot,
        ItemStack expected) {
        ItemStack current = inventory.readInventorySlot(slot);
        ItemStack reference = originalSlots == null ? current : originalSlots[slot];
        if (reference != expected && (reference != null || expected == null || expected.stackSize > 0)) return false;
        return originalSlots == null || ItemStack.areItemStacksEqual(current, reference);
    }

    // In-place durability and NBT changes keep the same reference. A depleted stack may leave an empty slot.
    @Desugar
    private record SwapRecord(int hotbarSlot, int sourceSlot, ItemStack displaced, ItemStack tool) {}
}
