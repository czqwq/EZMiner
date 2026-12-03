package com.czqwq.EZMiner.chain.execution;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;

import com.czqwq.EZMiner.EZMiner;

/** Optional, reflection-only Game of Light integration. All entry points run on the server thread. */
public final class LootGamesLightGameBridge {

    private static final double MAX_DISTANCE_SQ = 64.0 * 64.0;
    private static final int MAX_INPUTS_PER_TICK = 64;
    private static boolean checked;
    private static boolean available;
    private static Class<?> masterTileClass;
    private static Class<?> waitingStartClass;
    private static Class<?> showSequenceClass;
    private static Class<?> waitingSequenceClass;
    private static Method getGame;
    private static Method getStage;
    private static Method switchStage;
    private static Method onClick;
    private static Method symbolPos;
    private static Method save;
    private static Method resetTimer;
    private static Constructor<?> waitingSequenceConstructor;
    private static Object centerPos;
    private static Object leftClick;
    private static Field shownSequence;
    private static Field inputSequence;
    private static Field currentSymbol;

    private static synchronized boolean isAvailable() {
        if (checked) return available;
        checked = true;
        try {
            String gol = "ru.timeconqueror.lootgames.minigame.gol.";
            masterTileClass = Class.forName("ru.timeconqueror.lootgames.common.block.tile.GOLMasterTile");
            Class<?> gameClass = Class.forName(gol + "GameOfLight");
            Class<?> stageClass = Class.forName("ru.timeconqueror.lootgames.api.minigame.LootGame$Stage");
            Class<?> posClass = Class.forName("ru.timeconqueror.lootgames.api.util.Pos2i");
            Class<?> clickClass = Class.forName("ru.timeconqueror.lootgames.utils.MouseClickType");
            waitingStartClass = Class.forName(gol + "GameOfLight$StageWaitingStart");
            showSequenceClass = Class.forName(gol + "GameOfLight$StageShowSequence");
            waitingSequenceClass = Class.forName(gol + "GameOfLight$StageWaitingForSequence");
            getGame = masterTileClass.getMethod("getGame");
            getStage = gameClass.getMethod("getStage");
            switchStage = gameClass.getMethod("switchStage", stageClass);
            onClick = gameClass.getMethod("onClick", EntityPlayer.class, posClass, clickClass);
            symbolPos = Class.forName(gol + "Symbol")
                .getMethod("getPos");
            save = gameClass.getMethod("save");
            resetTimer = gameClass.getDeclaredMethod("resetTimer");
            resetTimer.setAccessible(true);
            waitingSequenceConstructor = waitingSequenceClass.getConstructor(gameClass, List.class);
            centerPos = posClass.getConstructor(int.class, int.class)
                .newInstance(1, 1);
            // Avoid a compile-time dependency on LootGames, including its enum types.
            leftClick = clickClass.getField("LEFT")
                .get(null);
            shownSequence = showSequenceClass.getDeclaredField("sequence");
            inputSequence = waitingSequenceClass.getDeclaredField("sequence");
            currentSymbol = waitingSequenceClass.getDeclaredField("currentSymbol");
            shownSequence.setAccessible(true);
            inputSequence.setAccessible(true);
            currentSymbol.setAccessible(true);
            available = true;
            EZMiner.LOG.info("EZMiner: LootGames Game of Light assistant available (reflection only).");
        } catch (ClassNotFoundException e) {
            EZMiner.LOG.debug("EZMiner: LootGames Game of Light API not found.");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            EZMiner.LOG.warn("EZMiner: LootGames Game of Light assistant unavailable.", e);
        }
        return available;
    }

    /** Finds only nearby, loaded games; no chunk loading and no cached stage/answer snapshots. */
    public TileEntity findNearestBoard(EntityPlayerMP player) {
        if (!isAvailable()) return null;
        TileEntity nearest = null;
        double nearestDistance = MAX_DISTANCE_SQ;
        for (Object entry : player.worldObj.loadedTileEntityList) {
            if (!(entry instanceof TileEntity tile) || !isLiveBoard(player, tile)) continue;
            double distance = distanceSq(player, tile);
            if (distance < nearestDistance) {
                nearest = tile;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    public boolean isLiveBoard(EntityPlayerMP player, TileEntity tile) {
        return available && tile != null
            && masterTileClass.isInstance(tile)
            && !tile.isInvalid()
            && tile.getWorldObj() == player.worldObj
            && distanceSq(player, tile) <= MAX_DISTANCE_SQ
            && player.worldObj.blockExists(tile.xCoord, tile.yCoord, tile.zCoord)
            && player.worldObj.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }

    private static double distanceSq(EntityPlayerMP player, TileEntity tile) {
        // The master is just outside the north-west corner of the 3x3 playing field.
        return player.getDistanceSq(tile.xCoord + 2.5, tile.yCoord + 0.5, tile.zCoord + 2.5);
    }

    /**
     * Starts a waiting game, skips its display, and submits at most one round per tick. Long custom
     * sequences resume at LootGames' live input cursor next tick; native clicks retain rewards,
     * achievements and round/stage progression. Never mutate the answer or the round counters.
     *
     * @return true only when a sequence was completed (the caller then starts its cooldown)
     */
    public boolean solveRound(EntityPlayerMP player, TileEntity tile, boolean canInput) {
        if (player.worldObj.isRemote || !isLiveBoard(player, tile)) return false;
        try {
            Object game = getGame.invoke(tile);
            Object stage = getStage.invoke(game);
            if (waitingStartClass.isInstance(stage)) {
                if (!canInput) return false;
                onClick.invoke(game, player, centerPos, leftClick);
                stage = getStage.invoke(game);
            }
            if (showSequenceClass.isInstance(stage)) {
                List<?> sequence = (List<?>) shownSequence.get(stage);
                if (sequence.isEmpty()) return false;
                // switchStage performs onEnd, timer reset, save, stage packet and onStart. A
                // direct field replacement would leave both the timer and client state stale.
                Object input = waitingSequenceConstructor.newInstance(game, new ArrayList<>(sequence));
                switchStage.invoke(game, input);
                stage = getStage.invoke(game);
            }
            if (!waitingSequenceClass.isInstance(stage)) return false;
            // Skip every display even while cooling down. Treat the active assistant as input
            // activity so a cooldown longer than LootGames' timeout cannot fail the game. On key
            // release Manager stops calling us, and the normal timeout immediately resumes.
            resetTimer.invoke(game);
            if (!canInput) return false;
            List<?> sequence = (List<?>) inputSequence.get(stage);
            for (int i = 0; i < MAX_INPUTS_PER_TICK; i++) {
                if (!isLiveBoard(player, tile) || getStage.invoke(game) != stage) return false;
                int index = currentSymbol.getInt(stage);
                if (index < 0 || index >= sequence.size()) return false;
                Object pos = symbolPos.invoke(sequence.get(index));
                onClick.invoke(game, player, pos, leftClick);
                // A successful last input starts a new display stage or destroys the master on
                // game win. Stop here, even when cooldown is zero: never solve many rounds at once.
                if (!isLiveBoard(player, tile) || getStage.invoke(game) != stage) return true;
            }
            save.invoke(game);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // A changed optional API must fail closed, without retry/log spam every server tick.
            available = false;
            EZMiner.LOG.warn("EZMiner: LootGames Game of Light assistant disabled after an API failure.", e);
        }
        return false;
    }
}
