package com.czqwq.EZMiner.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.joml.Vector3i;

import com.czqwq.EZMiner.chain.state.ChainClientState;
import com.czqwq.EZMiner.core.MinerModeState;

/** Holds client-side view of the player's current mining mode and chain state. */
public class ClientStateContainer {

    public MinerModeState minerModeState = new MinerModeState();
    public ChainClientState chainClientState = new ChainClientState();
    /** Number of blocks mined in the current chain operation. Updated by runtime sync packets. */
    public volatile int chainedBlockCount = 0;
    /** Elapsed time in milliseconds of the current chain operation. Updated by runtime sync packets. */
    public volatile long chainElapsedMs = 0L;
    /** Number of blocks currently rendered in preview on the client. */
    public volatile int previewRenderedCount = 0;

    /**
     * World positions of minesweeper bombs that have been flagged in the current session.
     * Written by the Netty IO thread (packet handler), read by the render thread; thread-safe via
     * {@link CopyOnWriteArrayList}.
     */
    public final List<Vector3i> minesweeperFlaggedPositions = new CopyOnWriteArrayList<>();

    /**
     * Monotonically increasing counter bumped whenever {@link #minesweeperFlaggedPositions} changes.
     * {@code volatile} so the render thread always sees the latest value.
     */
    public volatile int minesweeperFlaggedVersion = 0;

    /**
     * Client-side timestamp (epoch ms) when the minesweeper probe cooldown expires.
     * Updated each time a {@link com.czqwq.EZMiner.chain.network.PacketMinesweeperMark} is received.
     * The HUD computes {@code remaining = max(0, minesweeperNextProbeClientMs - now)}.
     */
    public volatile long minesweeperNextProbeClientMs = 0L;
    /**
     * Client-side timestamp (epoch ms) when the Sudoku probe cooldown expires.
     * Updated each time a {@link com.czqwq.EZMiner.chain.network.PacketSudokuFill} is received.
     * Independent from {@link #minesweeperNextProbeClientMs} so the two modes don't interfere.
     */
    public volatile long sudokuNextProbeClientMs = 0L;
    /**
     * Client-side timestamp (epoch ms) when the prospecting probe cooldown expires.
     * Updated each time a {@link com.czqwq.EZMiner.chain.network.PacketProspectState} is received.
     * Independent from the minesweeper/sudoku deadlines so the modes don't interfere.
     */
    public volatile long prospectNextProbeClientMs = 0L;
    /** Independent server-authoritative deadline for the Game of Light assistant. */
    public volatile long lightGameNextSolveClientMs = 0L;

    /** Adds a newly-flagged mine position and bumps the version counter. */
    public void addMinesweeperMark(Vector3i pos) {
        minesweeperFlaggedPositions.add(pos);
        minesweeperFlaggedVersion++;
    }

    /** Clears all flagged mine positions and bumps the version counter. */
    public void clearMinesweeperMarks() {
        minesweeperFlaggedPositions.clear();
        minesweeperFlaggedVersion++;
    }

    // ── Sudoku assistant state ──────────────────────────────────────────────

    /**
     * World positions of the Sudoku cells the assistant has filled (one entry per filled cell).
     * Written by the Netty IO thread, read by the render thread; thread-safe via
     * {@link CopyOnWriteArrayList}.
     */
    public final List<Vector3i> sudokuFilledPositions = new CopyOnWriteArrayList<>();

    /** Monotonically increasing counter bumped whenever {@link #sudokuFilledPositions} changes. */
    public volatile int sudokuFilledVersion = 0;

    /** Adds a newly-filled Sudoku cell position and bumps the version counter. */
    public void addSudokuFill(Vector3i pos) {
        sudokuFilledPositions.add(pos);
        sudokuFilledVersion++;
    }

    /** Clears all Sudoku filled-cell positions and bumps the version counter. */
    public void clearSudokuFills() {
        sudokuFilledPositions.clear();
        sudokuFilledVersion++;
    }

    // ── Cached chain preview (server-authoritative pre-calculation) ──────────

    /** Server-authoritative pre-calculated block positions for cached chain preview rendering. */
    public volatile List<Vector3i> cachedPreviewPositions = null;
    /** Target block position the pre-calculation was performed against. */
    public volatile Vector3i cachedPreviewTarget = null;
    /** Dimension the pre-calculation was performed in. */
    public volatile int cachedPreviewDimension = 0;
    /** Monotonically increasing counter bumped when cached positions are updated. */
    public volatile int cachedPreviewVersion = 0;

    // ── Block swap result state ────────────────────────────────────────────

    /** Number of blocks swapped in the most recent block-swap operation. */
    public volatile int blockSwapResultCount = 0;
    /** Timestamp (epoch ms) of the most recent block-swap result packet. */
    public volatile long blockSwapResultTimestamp = 0L;
}
