package com.czqwq.EZMiner.chain.execution;

import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/** Server-thread cursor. Never retain a world or chunk beyond one harvest batch. */
public final class ChunkCachedHarvester {

    private Chunk current;

    /** The planner can outlive a loaded chunk. Never provide or generate a missing one. */
    public Chunk resolve(World world, int x, int y, int z) {
        if (world == null || world.isRemote
            || x < -30000000
            || x >= 30000000
            || z < -30000000
            || z >= 30000000
            || !world.blockExists(x, y, z)) return null;
        if (current == null || current.worldObj != world
            || !current.isChunkLoaded
            || current.xPosition != x >> 4
            || current.zPosition != z >> 4) {
            current = world.getChunkFromChunkCoords(x >> 4, z >> 4);
        }
        return current;
    }

    /**
     * Mirror World.setBlock(flag=2) with the already resolved chunk. Chunk.func_150807_a
     * owns the EndlessIDs-aware EBS write, metadata, breakBlock, dirty flag, precipitation
     * and height map (one ABOVE the highest opaque block). Snapshot capture stays in World.
     */
    public static boolean remove(World world, Chunk chunk, int x, int y, int z) {
        if (chunk == null || world.captureBlockSnapshots) return world.setBlock(x, y, z, Blocks.air, 0, 2);
        boolean removed = chunk.func_150807_a(x & 15, y, z & 15, Blocks.air, 0);
        world.func_147451_t(x, y, z);
        if (removed) world.markAndNotifyBlock(x, y, z, chunk, null, Blocks.air, 2);
        return removed;
    }
}
