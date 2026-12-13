package com.czqwq.EZMiner.chain.execution;

import java.lang.reflect.Field;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.FoodStats;

import org.joml.Vector3i;

import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Replaces vanilla exhaustion with configured per-block exhaustion.
 * For batched harvests, use {@link #getExhaustion} / {@link #setExhaustion}
 * around the batch to avoid per-block reflection overhead.
 */
public class ChainHarvestExhaustionStrategy {

    /** Reflected {@code FoodStats.foodExhaustionLevel} (SRG: {@code field_75126_c}). */
    private static final Field FOOD_EXHAUSTION_LEVEL = ReflectionHelper
        .findField(FoodStats.class, "foodExhaustionLevel", "field_75126_c");

    /**
     * Harvests one position and charges the configured exhaustion <strong>only when the harvest
     * actually happened</strong>.
     *
     * <p>
     * The previous body applied {@code exhaustionBefore + configuredExhaustion} unconditionally and
     * merely returned the {@code harvested} flag, so a crop position whose adapter declined the
     * harvest (e.g. a mature crop that cannot be re-planted, or a non-crop block reached through the
     * crop path) still drained the player's hunger. The batched block paths never did this — they
     * multiply by the number of blocks actually removed.
     * </p>
     */
    public boolean harvestWithConfiguredExhaustion(EntityPlayerMP player, Vector3i pos, float configuredExhaustion,
        ChainActionExecutor actionExecutor) {
        FoodStats food = player.getFoodStats();
        float exhaustionBefore = getExhaustion(food);
        boolean harvested = actionExecutor.execute(pos, player);
        if (!harvested) return false;
        applyBatch(food, exhaustionBefore, 1, configuredExhaustion, player.capabilities.isCreativeMode);
        return true;
    }

    public void applyBatch(FoodStats food, float before, int harvested, float cost, boolean creative) {
        if (harvested <= 0) return;
        // FoodStats.onUpdate consumes exhaustion only when it exceeds 4. Clamping to 4
        // made sustained chain mining free. Use vanilla's accumulator cap instead.
        setExhaustion(food, creative ? before : Math.min(40.0F, before + harvested * cost));
    }

    public float getExhaustion(FoodStats food) {
        try {
            return FOOD_EXHAUSTION_LEVEL.getFloat(food);
        } catch (IllegalAccessException ex) {
            return 0f;
        }
    }

    public void setExhaustion(FoodStats food, float newValue) {
        try {
            FOOD_EXHAUSTION_LEVEL.setFloat(food, newValue);
        } catch (IllegalAccessException ignored) {}
    }
}
