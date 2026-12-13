package com.czqwq.EZMiner.chain.execution;

import static org.junit.Assert.*;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Queue;

import net.minecraft.util.FoodStats;

import org.joml.Vector3i;
import org.junit.Test;

import com.czqwq.EZMiner.chain.planning.CachedPositionsPlanningTask;

public class HarvestBatchTest {

    @Test
    public void staleCandidatesStillConsumeBudget() {
        Queue<Vector3i> queue = new ArrayDeque<>(Collections.nCopies(65536, new Vector3i()));
        ChainExecutor executor = new ChainExecutor(new BlockHarvestActionExecutor());
        assertEquals(16, executor.executeBatch(queue, 16, pos -> true, pos -> true));
        assertEquals(65536 - 16, queue.size());
    }

    @Test
    public void waitingForHandoffRetainsHeadWithoutGrowingBacklog() {
        Queue<Vector3i> queue = new ArrayDeque<>();
        Vector3i head = new Vector3i();
        CachedPositionsPlanningTask task = new CachedPositionsPlanningTask(Collections.nCopies(2048, head));
        ChainExecutor executor = new ChainExecutor(new BlockHarvestActionExecutor());
        for (int tick = 0; tick < 40; tick++) {
            task.fillBatch(queue, 16);
            assertEquals(0, executor.executeBatch(queue, 16, pos -> false, pos -> true));
            assertSame(head, queue.peek());
        }
        assertEquals(16, task.consumedCount());
        assertEquals(16, executor.executeBatch(queue, 16, pos -> true, pos -> true));
        assertEquals(16, task.fillBatch(queue, 16));
    }

    @Test
    public void chargesOnlySuccessfulSurvivalHarvests() {
        ChainHarvestExhaustionStrategy strategy = new ChainHarvestExhaustionStrategy();
        FoodStats food = new FoodStats();
        food.addExhaustion(3.9f);
        strategy.applyBatch(food, 3.9f, 16, 0.025f, false);
        assertEquals(4.3f, strategy.getExhaustion(food), 0.0001f);
        strategy.applyBatch(food, 4.3f, 0, 1, false);
        assertEquals(4.3f, strategy.getExhaustion(food), 0.0001f);
        strategy.applyBatch(food, 4.3f, 4096, 1, true);
        assertEquals(4.3f, strategy.getExhaustion(food), 0.0001f);
        strategy.applyBatch(food, 4.3f, 4096, 1, false);
        assertEquals(40f, strategy.getExhaustion(food), 0f);
    }
}
