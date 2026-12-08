package com.czqwq.EZMiner.core;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.network.MainThreadEnforcer;
import com.czqwq.EZMiner.network.PacketServerConfig;
import com.czqwq.EZMiner.toolswap.server.ToolSwapServerService;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Singleton that tracks a {@link Manager} per online player.
 */
public class PlayerManager {

    public static final Logger LOG = LogManager.getLogger();

    /** Singleton instance – set in serverStarting. */
    public static PlayerManager instance;

    /**
     * Per-player managers, keyed by UUID.
     *
     * <p>
     * Concurrent because 1.7.10 netty IO-thread packet handlers read this map
     * (PacketKeyState, PacketChainModeSwitch, PacketMinerConfig,
     * PacketSaveServerConfig, PacketReloadServerConfig) while the server thread
     * adds/removes entries on login/logout. A plain HashMap would risk table
     * corruption on concurrent get+put/remove.
     */
    public final Map<UUID, Manager> managers = new ConcurrentHashMap<>();

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP mp = (EntityPlayerMP) event.player;
        EZMiner.chainLifecycleService.onPlayerLogin(mp);
        Manager mgr = new Manager(mp);
        managers.put(mp.getUniqueID(), mgr);
        mgr.registry();
        // Push server config limits to the client so preview/HUD reflects actual constraints
        // immediately on join, before any chain operation is started.
        EZMiner.network.network.sendTo(PacketServerConfig.buildForPlayer(mp), mp);
        LOG.info("Registered manager for player: {} ({})", mp.getDisplayName(), mp.getUniqueID());
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP mp = (EntityPlayerMP) event.player;
        if (!managers.containsKey(mp.getUniqueID())) {
            ToolSwapServerService.onLogout(mp);
            LOG.warn("No manager found for logging-out player: {}", mp.getDisplayName());
            return;
        }
        EZMiner.chainLifecycleService.onPlayerLogout(mp, managers);
        LOG.info("Unregistered manager for player: {} ({})", mp.getDisplayName(), mp.getUniqueID());
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP mp = (EntityPlayerMP) event.player;
        EZMiner.chainLifecycleService.onPlayerDimensionChanged(mp, managers);
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP mp = (EntityPlayerMP) event.player;
        EZMiner.chainLifecycleService.onPlayerRespawn(mp, managers);
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world == null || event.world.isRemote) return;
        EZMiner.chainLifecycleService.onWorldUnload(managers);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        // Drain packet handlers that were deferred off the netty IO thread onto the
        // server thread (see MainThreadEnforcer). Runs once per server tick, on the
        // server thread.
        if (event.phase == TickEvent.Phase.START) {
            ToolSwapServerService.retryRestores();
            MainThreadEnforcer.drainDeferred();
        }
    }

    public void registry() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        LOG.info("PlayerManager registered.");
    }
}
