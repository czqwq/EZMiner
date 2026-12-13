package com.czqwq.EZMiner.chain.execution;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.profiler.Profiler;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;

import org.junit.Test;

import com.czqwq.EZMiner.chain.execution.ChunkBlockWriteHelper.RemovedBlock;
import com.czqwq.EZMiner.compat.RemovedByPlayerBridge;

public class HarvestWorldTest {

    static class TestWorld extends World {

        int lookups;
        boolean loaded = true;
        int notifications;
        int reads;
        final Block neighbour = new Block(Material.rock) {

            @Override
            public void onNeighborBlockChange(World world, int x, int y, int z, Block source) {
                notifications++;
            }
        };

        TestWorld() {
            super(
                null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(1, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return loaded && y >= 0 && y <= 255;
        }

        @Override
        public Chunk getChunkFromChunkCoords(int x, int z) {
            lookups++;
            Chunk chunk = new Chunk(this, x, z);
            chunk.isChunkLoaded = true;
            return chunk;
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            reads++;
            return neighbour;
        }
    }

    @Test
    public void negativeZKeepsDistinctColumns() {
        TestWorld world = new TestWorld();
        ChunkBlockWriteHelper.notifyBatchNeighborChange(
            world,
            Arrays.asList(new RemovedBlock(1, 64, -8, Blocks.stone), new RemovedBlock(3, 64, -8, Blocks.stone)));
        assertEquals(11, world.notifications);
    }

    @Test
    public void verticalBoundsDoNotMaskValidNeighbours() {
        TestWorld world = new TestWorld();
        ChunkBlockWriteHelper.notifyBatchNeighborChange(
            world,
            Arrays.asList(
                new RemovedBlock(0, 0, 0, world.neighbour),
                new RemovedBlock(0, 254, 0, world.neighbour),
                new RemovedBlock(1 << 24, 0, 0, world.neighbour)));
        assertEquals(16, world.notifications);
    }

    @Test
    public void cursorOnlyResolvesLoadedChunks() {
        TestWorld world = new TestWorld();
        ChunkCachedHarvester cursor = new ChunkCachedHarvester();
        Chunk first = cursor.resolve(world, -16, 0, -16);
        assertSame(first, cursor.resolve(world, -1, 255, -1));
        assertEquals(1, world.lookups);
        assertNotSame(first, cursor.resolve(world, 0, 0, -1));
        assertEquals(2, world.lookups);
        assertNull(cursor.resolve(world, 0, 256, 0));
        assertNull(cursor.resolve(world, 30000000, 0, 0));
        world.loaded = false;
        assertNull(cursor.resolve(world, 0, 0, -1));
        assertNull(cursor.resolve(world, 32, 0, -1));
        assertEquals(2, world.lookups);
    }

    @Test
    public void preservesBothForgeRemovalHooks() {
        TestWorld world = new TestWorld();
        assertFalse(RemovedByPlayerBridge.overridesRemovedByPlayer(world.neighbour));
        assertTrue(RemovedByPlayerBridge.overridesRemovedByPlayer(new Block(Material.rock) {

            @Override
            public boolean removedByPlayer(World w, EntityPlayer p, int x, int y, int z) {
                return false;
            }
        }));
        assertTrue(RemovedByPlayerBridge.overridesRemovedByPlayer(new Block(Material.rock) {

            @Override
            public boolean removedByPlayer(World w, EntityPlayer p, int x, int y, int z, boolean drops) {
                return false;
            }
        }));
    }

    @Test
    public void cachedWritePreservesLightAndSnapshotRouting() {
        List<String> calls = new ArrayList<>();
        TestWorld world = new TestWorld() {

            @Override
            public boolean func_147451_t(int x, int y, int z) {
                calls.add("light");
                return true;
            }

            @Override
            public void markAndNotifyBlock(int x, int y, int z, Chunk chunk, Block oldBlock, Block newBlock,
                int flags) {
                assertEquals(2, flags);
                calls.add("notify");
            }

            @Override
            public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
                assertEquals(2, flags);
                calls.add("world");
                return true;
            }
        };
        Chunk chunk = new Chunk(world, -1, 1) {

            @Override
            public boolean func_150807_a(int x, int y, int z, Block block, int meta) {
                assertEquals(15, x);
                assertEquals(3, z);
                assertEquals(0, meta);
                assertSame(Blocks.air, block);
                calls.add("chunk");
                return y > 0;
            }
        };
        assertTrue(ChunkCachedHarvester.remove(world, chunk, -1, 80, 19));
        assertFalse(ChunkCachedHarvester.remove(world, chunk, -1, 0, 19));
        world.captureBlockSnapshots = true;
        assertTrue(ChunkCachedHarvester.remove(world, chunk, -1, 80, 19));
        assertEquals(Arrays.asList("chunk", "light", "notify", "chunk", "light", "world"), calls);
    }

    /** In-memory workload, no disk, players or network. Timings are diagnostic only. */
    @Test
    public void notificationWorkload() {
        TestWorld world = new TestWorld();
        for (int count : new int[] { 16, 64, 1024, 4096 }) {
            List<RemovedBlock> removed = new ArrayList<>();
            for (int i = 0; i < count; i++)
                removed.add(new RemovedBlock(32 + (i & 15), 64 + (i >> 8), 32 + ((i >> 4) & 15), Blocks.stone));
            int iterations = 65536 / count;
            long[] times = new long[9];
            for (int sample = -3; sample < times.length; sample++) {
                world.notifications = world.reads = 0;
                long start = System.nanoTime();
                for (int i = 0; i < iterations; i++) ChunkBlockWriteHelper.notifyBatchNeighborChange(world, removed);
                if (sample >= 0) times[sample] = (System.nanoTime() - start) / iterations;
            }
            int expected = count == 16 ? 82 : count == 64 ? 232 : count == 1024 ? 1792 : 5632;
            assertEquals(expected * iterations, world.notifications);
            assertEquals((expected + count) * iterations, world.reads);
            Arrays.sort(times);
            System.out.println(
                "neighbors count=" + count
                    + " median ns/batch="
                    + times[4]
                    + " reads="
                    + world.reads / iterations
                    + " callbacks="
                    + world.notifications / iterations);
        }
    }
}
