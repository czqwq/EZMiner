package com.czqwq.EZMiner.chain.execution;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.czqwq.EZMiner.EZMiner;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/** Batched notifications for flag-2 chain removals. */
public final class ChunkBlockWriteHelper {

    private ChunkBlockWriteHelper() {}

    /**
     * One removed block during a chain-mining batch: world position plus the block
     * that was there (needed to keep neighbour notifications faithful to vanilla,
     * which passes the *old* block into {@code onNeighborBlockChange}).
     */
    public static final class RemovedBlock {

        public final int x;
        public final int y;
        public final int z;
        public final Block oldBlock;

        public RemovedBlock(int x, int y, int z, Block oldBlock) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.oldBlock = oldBlock;
        }
    }

    /**
     * Fires neighbour block notifications for every position in a chain-mining
     * batch, deduplicated so each neighbour coordinate is notified at most once.
     *
     * <p>
     * This is what vanilla {@code World.setBlock(..., flag & 1)} does per block
     * (notify the 6 neighbours' {@code onNeighborBlockChange}). Skipping it is
     * the root cause of "floating" water / sand / gravel / attached blocks after
     * chain mining: liquids only flow and falling blocks only fall when their
     * {@code onNeighborBlockChange} fires. Because it is invoked once per batch
     * (not once per block) and skips already-air neighbours, only the callbacks scale with the exposed surface.
     * Enumeration is still linear in the number of removals.
     *
     * <p>
     * Caller gates this behind {@code Config.notifyNeighborsOnChainBreak}
     * (default on).
     *
     * @param world   server world being modified
     * @param removed the batch of removed positions with their old blocks
     */
    public static void notifyBatchNeighborChange(World world, List<RemovedBlock> removed) {
        if (world == null || world.isRemote || removed == null || removed.isEmpty()) return;
        // Primitive keys avoid six boxed Longs per removal. Keep both horizontal coordinates
        // within 26 bits: sign extension from a negative Z used to erase X entirely.
        LongOpenHashSet notified = new LongOpenHashSet(Math.max(16, removed.size() * 3));
        for (RemovedBlock rb : removed) {
            int x = rb.x, y = rb.y, z = rb.z;
            for (int axis = 0; axis < 6; axis++) {
                int nx = x + NEIGHBOR_DX[axis];
                int ny = y + NEIGHBOR_DY[axis];
                int nz = z + NEIGHBOR_DZ[axis];
                if (ny < 0 || ny >= 256) continue;
                long key = ((long) nx << 34) | ((nz & 0x3ffffffL) << 8) | ny;
                if (!notified.add(key)) continue;
                // Guard the read: World.getBlock routes through ChunkProviderServer.provideChunk,
                // which loads/generates the chunk synchronously on the server thread
                // (loadChunkOnProvideRequest). Hodgepodge's MixinWorld_PreventChunkLoading only
                // wraps World.getBlock *inside* notifyBlockOfNeighborChange — which this method
                // deliberately calls directly — so without this check EZMiner could load a chunk
                // on every batch along the loaded-region border. Same guard as
                // flagNeighbouringLeavesForDecay below.
                if (!world.blockExists(nx, ny, nz)) continue;
                Block nb = world.getBlock(nx, ny, nz);
                if (nb == null || nb == Blocks.air) continue;
                // Notify one neighbour of the block change. Direct onNeighborBlockChange
                // (identical to World.notifyBlockOfNeighborChange's body) so no
                // World-layer wrapper (e.g. Hodgepodge MixinWorld_PreventChunkLoading)
                // can intercept it, and so a single misbehaving neighbour cannot abort
                // the rest of the batch.
                try {
                    nb.onNeighborBlockChange(world, nx, ny, nz, rb.oldBlock);
                } catch (Exception e) {
                    EZMiner.LOG.warn(
                        "EZMiner notifyNeighborsOnChainBreak: neighbour ({},{},{}) onNeighborBlockChange failed",
                        nx,
                        ny,
                        nz,
                        e);
                }
                // CoFH Core replaces water with BlockTickingWater (a BlockDynamicLiquid)
                // whose onNeighborBlockChange is a no-op for water — fill the vacated
                // cavity directly (vanilla func_149813_h semantics).
                com.czqwq.EZMiner.compat.CoFHWaterBridge.ensureWaterFlowUpdate(world, nb, nx, ny, nz);
                // Bush family (tall grass/flowers/ferns): guarantee a lost-support plant
                // pops even if its own onNeighborBlockChange was co-opted by another mod.
                com.czqwq.EZMiner.compat.BushSupportBridge.popIfUnsupported(world, nb, nx, ny, nz);
            }
        }
        // Water support sweep: for every mined block, walk the column above it and fill
        // any water whose support is now air — independent of the 6-face neighbour
        // enumeration, so it also fixes water left floating by earlier mining.
        for (RemovedBlock rb : removed) {
            com.czqwq.EZMiner.compat.CoFHWaterBridge.sweepFloatingWaterAbove(world, rb.x, rb.y, rb.z);
        }
        // Force the affected region to re-render on clients (including the local world
        // in single player). Server-side reactions (water->flowing, tall grass popping,
        // sand falling) become visible even if a per-block S23 was coalesced/lost.
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (RemovedBlock rb : removed) {
            minX = Math.min(minX, rb.x);
            minY = Math.min(minY, rb.y);
            minZ = Math.min(minZ, rb.z);
            maxX = Math.max(maxX, rb.x);
            maxY = Math.max(maxY, rb.y);
            maxZ = Math.max(maxZ, rb.z);
        }
        minY = Math.max(0, minY - 1);
        maxY = Math.min(255, maxY + 1);
        // Only force-relight/remesh compact regions; large veins rely on per-block
        // S23 updates to avoid pathological client-side re-render cost.
        int w = maxX - minX;
        int d = maxZ - minZ;
        if ((long) (w + 1) * (d + 1) <= 32 * 32) {
            world.markBlockRangeForRenderUpdate(minX - 1, minY, minZ - 1, maxX + 1, maxY, maxZ + 1);
        }
    }

    private static final int[] NEIGHBOR_DX = { -1, 1, 0, 0, 0, 0 };
    private static final int[] NEIGHBOR_DY = { 0, 0, -1, 1, 0, 0 };
    private static final int[] NEIGHBOR_DZ = { 0, 0, 0, 0, -1, 1 };

    /**
     * Flags neighbouring leaf blocks for vanilla decay when a wood (log) block is
     * removed. Mirrors {@code BlockLeaves.breakBlock}: setting the bit-8 flag via
     * {@code Block.beginLeavesDecay} lets each leaf's own random tick run the
     * log-distance scan and remove out-of-range leaves. This also covers modded wood without a decay hook.
     *
     * <p>
     * O(1) per harvested block: the 26-neighbour walk only happens for wood
     * blocks (non-wood mining pays nothing), and non-leaf neighbours are skipped
     * on the {@code Block.isLeaves} check before any world write.
     *
     * @param world   server world
     * @param x,y,z   position of the removed block
     * @param removed the removed block (must be the log that was there)
     */
    public static void flagNeighbouringLeavesForDecay(World world, int x, int y, int z, Block removed) {
        if (world == null || world.isRemote
            || removed == null
            || removed.getMaterial() != net.minecraft.block.material.Material.wood) return;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    int nx = x + dx;
                    int ny = y + dy;
                    int nz = z + dz;
                    if (!world.blockExists(nx, ny, nz)) continue;
                    Block nb = world.getBlock(nx, ny, nz);
                    if (nb == null || !nb.isLeaves(world, nx, ny, nz)) continue;
                    nb.beginLeavesDecay(world, nx, ny, nz);
                }
            }
        }
    }

}
