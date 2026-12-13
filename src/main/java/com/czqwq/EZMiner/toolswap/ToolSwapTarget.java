package com.czqwq.EZMiner.toolswap;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.czqwq.EZMiner.compat.GT5ToolDurabilityBridge;
import com.github.bsideup.jabel.Desugar;

/** A live block and metadata at a loaded position. */
@Desugar
public record ToolSwapTarget(int x, int y, int z, Block block, int meta) {

    public static ToolSwapTarget find(World world, int x, int y, int z) {
        if (world == null || !world.blockExists(x, y, z)) return null;
        Block block = world.getBlock(x, y, z);
        if (block == null || block.isAir(world, x, y, z)) return null;
        return new ToolSwapTarget(x, y, z, block, world.getBlockMetadata(x, y, z));
    }

    public boolean canSurvive(ItemStack tool, World world) {
        return GT5ToolDurabilityBridge.hasEnoughDurability(tool, block, world, x, y, z);
    }
}
