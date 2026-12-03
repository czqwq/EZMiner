package com.czqwq.EZMiner.core;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.chain.execution.VisualProspectingBridge;

/**
 * Tracks the current mining mode for a player (both client and server side).
 *
 * Main modes:
 * 0 = Blast mode (爆破模式)
 * 1 = Chain mode (连锁模式)
 * 2 = Special mode (特殊连锁模式)
 *
 * Blast sub-modes (blastMode):
 * 0 = All-blocks blast (无差别爆破)
 * 1 = Same-type filter (筛选爆破)
 * 2 = Tunnel blast (隧道爆破)
 * 3 = Ore-only blast (矿石爆破)
 * 4 = Logging blast (爆破伐木)
 * 5 = Inverse chain (反向连锁)
 * 6 = GT vein ore precise (矿脉连锁精准)
 *
 * Chain sub-modes (chainMode):
 * 0 = Basic chain (基础连锁)
 * 1 = Fuzzy chain (模糊模式 – same block type, any metadata)
 *
 * Special sub-modes (specialMode):
 * 0 = Minesweeper (扫雷模式)
 * 1 = Crop harvest (一键收作物)
 * 2 = Sudoku assistant (数独助手)
 * 3 = Virtual prospecting (虚拟探矿 – hidden when VisualProspecting is unavailable)
 * 4 = Block swap (方块交换)
 * 5 = Planting (种植模式 – 手持种子/树苗右键批量种植)
 * 6 = Game of Light assistant (灯光游戏助手)
 */
public class MinerModeState {

    public static final String[] MAIN_MODES = { "ezminer.mode.blast", // 0 爆破模式
        "ezminer.mode.chain", // 1 连锁模式
        "ezminer.mode.special", // 2 特殊模式
    };

    public static final String[] BLAST_MODES = { "ezminer.mode.blast.allBlocks", // 0
        "ezminer.mode.blast.sameType", // 1
        "ezminer.mode.blast.tunnel", // 2
        "ezminer.mode.blast.oreOnly", // 3
        "ezminer.mode.blast.logging", // 4
        "ezminer.mode.blast.inverse", // 5
        "ezminer.mode.blast.gtVeinOre", // 6
    };

    public static final String[] CHAIN_MODES = { "ezminer.mode.chain.basic", // 0
        "ezminer.mode.chain.fuzzy", // 1
        "ezminer.mode.chain.cached", // 2
        "ezminer.mode.chain.cached_fuzzy", // 3
    };
    public static final String[] SPECIAL_MODES = { "ezminer.mode.special.minesweeper", // 0
        "ezminer.mode.special.crop", // 1
        "ezminer.mode.special.sudoku", // 2
        "ezminer.mode.special.prospect", // 3 (hidden when VP is unavailable)
        "ezminer.mode.special.blockSwap", // 4
        "ezminer.mode.special.plant", // 5
        "ezminer.mode.special.lightGame", // 6
    };

    public int mainMode = 1; // default: chain mode
    public int blastMode = 0;
    public int chainMode = 0;
    public int specialMode = 0;

    /**
     * Highest valid index for each mode group.
     *
     * <p>
     * These are derived from the arrays above so a new sub-mode can never be unreachable: the
     * network layer used to clamp to duplicated literals, so adding a mode silently clamped a
     * legitimately-selected index away instead of accepting it. Keep the packet clamps pointed
     * at these.
     * </p>
     */
    public static final int MAX_MAIN_MODE_INDEX = MAIN_MODES.length - 1;
    public static final int MAX_BLAST_MODE_INDEX = BLAST_MODES.length - 1;
    public static final int MAX_CHAIN_MODE_INDEX = CHAIN_MODES.length - 1;
    public static final int MAX_SPECIAL_MODE_INDEX = SPECIAL_MODES.length - 1;

    /**
     * Number of chain sub-modes the player can currently select. Cached chain sub-modes
     * (indices 2 and 3) require {@link Config#enableCachedChain}; the cycling logic and the
     * network clamp must agree with this rather than with {@link #CHAIN_MODES}{@code .length}.
     */
    public int getChainModeCount() {
        return Config.enableCachedChain ? CHAIN_MODES.length : 2;
    }

    /**
     * True when the requested chain sub-mode is selectable in the current configuration.
     * Used to reject (rather than silently clamp) a mode switch that the admin cannot expose.
     */
    public static boolean isChainModeSelectable(int chainMode) {
        if (chainMode < 0 || chainMode > MAX_CHAIN_MODE_INDEX) return false;
        return Config.enableCachedChain || chainMode < 2;
    }

    /** True when the requested special sub-mode is selectable (see {@link #isSpecialModeVisible}). */
    public static boolean isSpecialModeSelectable(int specialMode) {
        if (specialMode < 0 || specialMode > MAX_SPECIAL_MODE_INDEX) return false;
        if (specialMode == 3) return VisualProspectingBridge.isVpAvailable();
        if (specialMode == 4) return Config.enableBlockSwapMode;
        return true;
    }

    // ===== Main mode =====
    public String nextMainMode() {
        mainMode = (mainMode + 1) % MAIN_MODES.length;
        return currentMainMode();
    }

    public String currentMainMode() {
        return MAIN_MODES[mainMode];
    }

    // ===== Sub-mode (dispatched by main mode) =====
    public String nextSubMode() {
        if (mainMode == 0) return nextBlastMode();
        if (mainMode == 1) return nextChainMode();
        return nextSpecialMode();
    }

    public String previousSubMode() {
        if (mainMode == 0) return previousBlastMode();
        if (mainMode == 1) return previousChainMode();
        return previousSpecialMode();
    }

    public String currentSubMode() {
        if (mainMode == 0) return currentBlastMode();
        if (mainMode == 1) return currentChainMode();
        return currentSpecialMode();
    }

    public int currentSubModeIndex() {
        if (mainMode == 0) return blastMode;
        if (mainMode == 1) return chainMode;
        return specialMode;
    }

    // ===== Blast sub-mode =====
    public String nextBlastMode() {
        blastMode = (blastMode + 1) % BLAST_MODES.length;
        return currentBlastMode();
    }

    public String previousBlastMode() {
        blastMode = (blastMode - 1 + BLAST_MODES.length) % BLAST_MODES.length;
        return currentBlastMode();
    }

    public String currentBlastMode() {
        return BLAST_MODES[blastMode];
    }

    // ===== Chain sub-mode =====
    private int visibleChainModeCount() {
        return Config.enableCachedChain ? CHAIN_MODES.length : 2; // basic(0), fuzzy(1)
    }

    public String nextChainMode() {
        int cnt = visibleChainModeCount();
        chainMode = (chainMode + 1) % cnt;
        if (!Config.enableCachedChain && chainMode >= 2) chainMode = 0;
        return currentChainMode();
    }

    public String previousChainMode() {
        int cnt = visibleChainModeCount();
        chainMode = (chainMode - 1 + cnt) % cnt;
        if (!Config.enableCachedChain && chainMode >= 2) chainMode = 0;
        return currentChainMode();
    }

    public String currentChainMode() {
        if (!Config.enableCachedChain && chainMode >= 2) chainMode = 0;
        return CHAIN_MODES[chainMode];
    }

    /**
     * Returns true when the player is in a cached chain sub-mode (server-side
     * pre-calculation with cached preview). Used by HUD, renderer, and mining
     * manager — all callers reference this single method rather than duplicating
     * the index check.
     *
     * <p>
     * Always returns {@code false} when {@link Config#enableCachedChain} is
     * {@code false}.
     */
    public boolean isCachedChainMode() {
        return Config.enableCachedChain && mainMode == 1 && (chainMode == 2 || chainMode == 3);
    }

    // ===== Special sub-mode =====
    /**
     * Returns whether the special sub-mode at {@code index} can be selected. Modes
     * with missing prerequisites (e.g. prospect without VisualProspecting) or
     * disabled by config are skipped by the cycling logic below.
     */
    private boolean isSpecialModeVisible(int index) {
        if (index == 3) return VisualProspectingBridge.isVpAvailable();
        if (index == 4) return Config.enableBlockSwapMode;
        return true;
    }

    public String nextSpecialMode() {
        int guard = SPECIAL_MODES.length;
        do {
            specialMode = (specialMode + 1) % SPECIAL_MODES.length;
        } while (!isSpecialModeVisible(specialMode) && --guard > 0);
        return currentSpecialMode();
    }

    public String previousSpecialMode() {
        int guard = SPECIAL_MODES.length;
        do {
            specialMode = (specialMode - 1 + SPECIAL_MODES.length) % SPECIAL_MODES.length;
        } while (!isSpecialModeVisible(specialMode) && --guard > 0);
        return currentSpecialMode();
    }

    public String currentSpecialMode() {
        if (!isSpecialModeVisible(specialMode)) specialMode = 0;
        return SPECIAL_MODES[specialMode];
    }
}
