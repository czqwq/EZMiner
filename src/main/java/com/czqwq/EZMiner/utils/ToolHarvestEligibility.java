package com.czqwq.EZMiner.utils;

import net.minecraft.block.Block;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.ForgeHooks;

import com.czqwq.EZMiner.compat.GT5ToolCompat;
import com.czqwq.EZMiner.compat.GT5ToolDurabilityBridge;
import com.czqwq.EZMiner.compat.TinkersConstructCompat;

/**
 * Shared harvest-eligibility rules for auto tool switching.
 *
 * Smart switching and break handoff share the same target and durability checks.
 */
public final class ToolHarvestEligibility {

    /** Minimum remaining durability for a tool to be considered usable. */
    public static final int MIN_REMAINING_DURABILITY = 2;

    private ToolHarvestEligibility() {}

    /** Remaining durability; unbreakable stacks map to {@link Long#MAX_VALUE}. */
    public static long remainingDurability(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.stackSize <= 0) return 0;
        if (TinkersConstructCompat.isTiCTool(stack)) {
            if (TinkersConstructCompat.isBroken(stack)) return 0;
            int remaining = TinkersConstructCompat.remainingDurability(stack);
            return remaining == Integer.MAX_VALUE ? Long.MAX_VALUE : remaining;
        }
        if (GT5ToolCompat.isGTTool(stack)) return GT5ToolDurabilityBridge.remainingDurability(stack);
        if (!stack.isItemStackDamageable()) return Long.MAX_VALUE;
        return Math.max(0, stack.getMaxDamage() - stack.getItemDamage());
    }

    /** True when the stack has at least the minimum durability reserve. */
    public static boolean hasDurabilityReserve(ItemStack stack) {
        return remainingDurability(stack) >= MIN_REMAINING_DURABILITY;
    }

    /**
     * Checks the required tool and level, using GT's own tool-type check for GT tools.
     */
    private static boolean canHarvest(ItemStack stack, Block block, int meta) {
        String tool = block.getHarvestTool(meta);
        if (GT5ToolCompat.isGTTool(stack)) {
            return GT5ToolCompat.canGTToolMineBlock(stack, block, meta)
                && (tool == null || GT5ToolCompat.getGTToolHarvestLevel(stack, tool) >= block.getHarvestLevel(meta));
        }
        if (tool != null) {
            return ForgeHooks.canToolHarvestBlock(block, meta, stack)
                || (stack.getItem() instanceof ItemShears && stack.getItem()
                    .canHarvestBlock(block, stack));
        }
        return block.getMaterial()
            .isToolNotRequired()
            || stack.getItem()
                .canHarvestBlock(block, stack)
            || TinkersConstructCompat.isTiCTool(stack);
    }

    /** A direct tool must harvest the target, improve on hand speed, and have durability left. */
    public static boolean isEligible(ItemStack stack, Block block, int meta) {
        if (block == null || stack == null || stack.getItem() == null) return false;
        try {
            if (GT5ToolCompat.isGTToolbox(stack) || !hasDurabilityReserve(stack)) return false;
            float speed = stack.getItem()
                .getDigSpeed(stack, block, meta);
            return speed > (GT5ToolCompat.isGTTool(stack) ? 0.0F : 1.0F) && canHarvest(stack, block, meta);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }
}
