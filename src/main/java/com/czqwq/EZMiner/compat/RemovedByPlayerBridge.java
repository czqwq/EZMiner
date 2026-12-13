package com.czqwq.EZMiner.compat;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/** Detect both Forge removal signatures. The six-argument default delegates to the legacy five-argument hook. */
public final class RemovedByPlayerBridge {

    /** Signature of {@code Block.removedByPlayer}. */
    private static final Class<?>[] PARAM_TYPES = { World.class, EntityPlayer.class, int.class, int.class, int.class,
        boolean.class };

    /** Per-block answer. Identity-keyed, so a modded block with its own override is probed once. */
    private static final ConcurrentHashMap<Block, Boolean> OVERRIDE_CACHE = new ConcurrentHashMap<>();

    private RemovedByPlayerBridge() {}

    /**
     * True when {@code block}'s class declares its own {@code removedByPlayer}, i.e. when the raw
     * {@code setBlock(..., air, 0, 2)} write would skip mod behaviour.
     */
    public static boolean overridesRemovedByPlayer(Block block) {
        if (block == null) return false;
        Boolean cached = OVERRIDE_CACHE.get(block);
        if (cached != null) return cached;

        boolean overrides;
        try {
            Method method = block.getClass()
                .getMethod("removedByPlayer", PARAM_TYPES);
            // The declaring class is Block itself only when nobody overrode it.
            overrides = method.getDeclaringClass() != Block.class || block.getClass()
                .getMethod("removedByPlayer", World.class, EntityPlayer.class, int.class, int.class, int.class)
                .getDeclaringClass() != Block.class;
        } catch (ReflectiveOperationException | SecurityException e) {
            // Preserve the block's own removal semantics if detection fails.
            overrides = true;
        }
        OVERRIDE_CACHE.put(block, overrides);
        return overrides;
    }

    /**
     * Cache size, exposed only so a verifier can sanity-check the probe is not unbounded in a test
     * harness. Never used by the harvest paths.
     */
    public static int cacheSize() {
        return OVERRIDE_CACHE.size();
    }
}
