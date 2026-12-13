package com.czqwq.EZMiner.chain.execution;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.IShearable;
import net.minecraftforge.event.world.BlockEvent;

import org.joml.Vector3i;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.compat.GT5ToolDurabilityBridge;
import com.czqwq.EZMiner.compat.NaturaSaguaroCompat;
import com.czqwq.EZMiner.compat.RemovedByPlayerBridge;
import com.czqwq.EZMiner.compat.ShearsHarvestBridge;
import com.czqwq.EZMiner.compat.TinkersConstructCompat;
import com.czqwq.EZMiner.compat.TinkersConstructLevelingBridge;
import com.czqwq.EZMiner.compat.WitcheryVampireBridge;
import com.czqwq.EZMiner.core.founder.DeterminingIdentical;

/** Server-thread harvest. Both write modes share the same protection, tool and drop ordering. */
public class BlockHarvestActionExecutor implements ChainActionExecutor {

    @Override
    public boolean execute(Vector3i pos, EntityPlayerMP player) {
        return execute(pos, player, null);
    }

    public boolean execute(Vector3i pos, EntityPlayerMP player, List<ChunkBlockWriteHelper.RemovedBlock> removed) {
        return harvest(pos, player, new ChunkCachedHarvester(), removed, false) != null;
    }

    /** A rejected tool stops the operator only when stopOnUnbreakable is enabled. */
    private boolean toolRejected;

    public boolean wasToolRejected() {
        return toolRejected;
    }

    /** Returns the original block only on success, so VP and Natura need no additional world reads. */
    public Block harvest(Vector3i pos, EntityPlayerMP player, ChunkCachedHarvester cursor,
        List<ChunkBlockWriteHelper.RemovedBlock> removed, boolean stopOnUnbreakable) {
        toolRejected = false;
        World world = player.worldObj;
        int x = pos.x, y = pos.y, z = pos.z;
        Chunk chunk = cursor.resolve(world, x, y, z);
        if (chunk == null) return null;
        Block block = chunk.getBlock(x & 15, y, z & 15);
        if (block == null || block == Blocks.air || block.isAir(world, x, y, z)) return null;
        int meta = chunk.getBlockMetadata(x & 15, y, z & 15);
        boolean creative = player.capabilities.isCreativeMode;
        boolean canHarvest = !creative
            && (block.canHarvestBlock(player, meta) || WitcheryVampireBridge.canHarvestWithBareHands(player));
        if (stopOnUnbreakable && !creative && !canHarvest) {
            toolRejected = true;
            return null;
        }
        // tryHarvestBlock itself does not check spawn protection. Check it once before either branch.
        if (DeterminingIdentical.isUnbreakable(player, block, x, y, z) || !world.canMineBlock(player, x, y, z))
            return null;
        if (block.hasTileEntity(meta) || DeterminingIdentical.isGTTileEntityCarrier(block)
            || RemovedByPlayerBridge.overridesRemovedByPlayer(block)) {
            return player.theItemInWorldManager.tryHarvestBlock(x, y, z) ? block : null;
        }

        if (!creative && !GT5ToolDurabilityBridge.hasEnoughDurability(player, block, world, x, y, z)) return null;
        BlockEvent.BreakEvent event = ChainBreakEventHelper.fireIfEnabledOrProtected(world, player, x, y, z);
        if (event != null && (event.isCanceled() || !matches(chunk, x, y, z, block, meta))) return null;

        if (!creative) {
            if (startBreak(player, block, x, y, z)) {
                // A veto is not a harvest. TiC autosmelt, however, can remove the block itself.
                return chunk.getBlock(x & 15, y, z & 15) == Blocks.air ? block : null;
            }
            if (!matches(chunk, x, y, z, block, meta)) return null;
        }
        // Use the event's adjusted XP. With events disabled, sample enchantments before a tool breaks.
        int xp = creative ? 0
            : event != null ? event.getExpToDrop()
                : XPDropHandler.computeHarvestXP(block, world, meta, player, x, y, z, canHarvest);
        if (!creative) {
            ItemStack stack = player.getCurrentEquippedItem();
            if (stack != null) {
                stack.func_150999_a(world, block, x, y, z, player);
                if (stack.stackSize == 0) player.destroyCurrentEquippedItem();
            }
        }
        block.onBlockHarvested(world, x, y, z, meta, player);
        // Callbacks can remove or replace a cell. Never apply the old block's removal to its replacement.
        if (!matches(chunk, x, y, z, block, meta)
            || !ChunkCachedHarvester.remove(world, Config.useChunkCachedHarvest ? chunk : null, x, y, z)) return null;
        if (removed != null && !world.captureBlockSnapshots) {
            removed.add(new ChunkBlockWriteHelper.RemovedBlock(x, y, z, block));
        }
        block.onBlockDestroyedByPlayer(world, x, y, z, meta);
        ChunkBlockWriteHelper.flagNeighbouringLeavesForDecay(world, x, y, z, block);
        if (canHarvest && !NaturaSaguaroCompat.maybeHarvest(world, player, x, y, z, block, meta)) {
            block.harvestBlock(world, player, x, y, z, meta);
        }
        if (xp > 0) XPDropHandler.handlePreComputedXP(world, block, x, y, z, xp, player);
        return block;
    }

    static boolean matches(Chunk chunk, int x, int y, int z, Block block, int meta) {
        return chunk.isChunkLoaded && chunk.getBlock(x & 15, y, z & 15) == block
            && chunk.getBlockMetadata(x & 15, y, z & 15) == meta;
    }

    private static boolean startBreak(EntityPlayerMP player, Block block, int x, int y, int z) {
        ItemStack held = player.getCurrentEquippedItem();
        if (held == null || held.getItem() == null) return false;
        if (TinkersConstructCompat.isTiCTool(held)) {
            // Replay modifiers without triggering recursive TiC area harvesting.
            TinkersConstructLevelingBridge.markBeforeBlockBreak(player, x, y, z);
            try {
                return TinkersConstructLevelingBridge.fireBeforeBlockBreak(player, x, y, z);
            } finally {
                TinkersConstructLevelingBridge.clearBlockBreak(x, y, z);
            }
        }
        // Vanilla shears already shear and damage in onBlockStartBreak, then return false.
        // Replace that hook with the collecting bridge, never run both. Keep custom item hooks intact.
        if (block instanceof IShearable && held.getItem()
            .getClass() == ItemShears.class) {
            ShearsHarvestBridge.fireIfShears(player, x, y, z, block);
            return false;
        }
        return held.getItem()
            .onBlockStartBreak(held, x, y, z, player);
    }

    /** Preserve input order, including across chunks. All entry points share the live checks above. */
    public int executeBatch(List<Vector3i> positions, EntityPlayerMP player) {
        ChunkCachedHarvester cursor = new ChunkCachedHarvester();
        List<ChunkBlockWriteHelper.RemovedBlock> removed = Config.notifyNeighborsOnChainBreak ? new ArrayList<>()
            : null;
        int harvested = 0;
        try {
            for (Vector3i pos : positions) {
                if (harvest(pos, player, cursor, removed, false) != null) harvested++;
            }
        } finally {
            ChunkBlockWriteHelper.notifyBatchNeighborChange(player.worldObj, removed);
        }
        return harvested;
    }

    /** A caller-provided snapshot may be stale. Never mine a replacement block. */
    public boolean executeWithPreResolved(Vector3i pos, EntityPlayerMP player, Block block, int meta) {
        ChunkCachedHarvester cursor = new ChunkCachedHarvester();
        Chunk chunk = cursor.resolve(player.worldObj, pos.x, pos.y, pos.z);
        return chunk != null && matches(chunk, pos.x, pos.y, pos.z, block, meta)
            && harvest(pos, player, cursor, null, false) != null;
    }
}
