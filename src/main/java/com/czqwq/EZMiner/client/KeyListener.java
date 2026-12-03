package com.czqwq.EZMiner.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.czqwq.EZMiner.ClientProxy;
import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.chain.network.PacketChainModeSwitch;
import com.czqwq.EZMiner.chain.network.PacketKeyState;
import com.czqwq.EZMiner.client.gui.HudConfigGui;
import com.czqwq.EZMiner.core.MinerModeState;
import com.czqwq.EZMiner.network.PacketMinerConfig;
import com.czqwq.EZMiner.utils.MessageUtils;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Client-side input handler.
 * <p>
 * Chain key (default: {@code `}) – hold to activate chain/blast, release to stop.<br>
 * Mode switch key (default: {@code V}) – tap to cycle the main mode (chain ↔ blast).<br>
 * Mouse scroll while chain key held – cycle the current sub-mode.
 */
@SideOnly(Side.CLIENT)
public class KeyListener {

    public static final KeyBinding KEY_CHAIN = new KeyBinding(
        "key.ezminer.chainKey",
        Keyboard.KEY_GRAVE,
        "key.categories.ezminer");
    public static final KeyBinding KEY_MODE_SWITCH = new KeyBinding(
        "key.ezminer.modeSwitch",
        Keyboard.KEY_V,
        "key.categories.ezminer");
    public static final KeyBinding KEY_HUD_CONFIG = new KeyBinding(
        "key.ezminer.hudConfig",
        Keyboard.KEY_NONE,
        "key.categories.ezminer");

    private boolean wasHoldingChain = false;
    /** Tracks whether chain is currently toggled on (only used in toggle mode). */
    private boolean chainToggled = false;

    @SubscribeEvent
    public void onInput(InputEvent event) {
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        MinerModeState state = proxy.clientState.minerModeState;

        // A screen opening swallows the key-release event (InputEvent is not dispatched while
        // mc.currentScreen != null), so the release edge below would never be seen and the server
        // would keep mining with the chain key stuck "held". Release proactively when a GUI is up.
        if (Minecraft.getMinecraft().currentScreen != null && wasHoldingChain) {
            stopChain();
            wasHoldingChain = false;
        }

        // ===== HUD config key =====
        if (KEY_HUD_CONFIG.isPressed()) {
            // Do NOT return before the hold-state machine below: that early return is what left the
            // chain running when the HUD-config GUI was opened while the chain key was held. Release
            // first, then open.
            if (wasHoldingChain) {
                stopChain();
                wasHoldingChain = false;
            }
            HudConfigGui.open();
            return;
        }

        // ===== Main-mode toggle =====
        if (KEY_MODE_SWITCH.isPressed()) {
            String mode = state.nextMainMode();
            MessageUtils.printSelfMessage(I18n.format("ezminer.message.mainMode") + ": " + I18n.format(mode));
            syncModeToServer(state);
            proxy.clientState.chainClientState.mainMode = state.mainMode;
        }

        boolean holding = KEY_CHAIN.getIsKeyPressed();
        boolean risingEdge = holding && !wasHoldingChain;

        if (Config.chainActivationMode == 1) {
            // ===== Toggle mode: one press activates, next press deactivates =====
            if (risingEdge) {
                chainToggled = !chainToggled;
                if (chainToggled) {
                    startChain(state);
                } else {
                    stopChain();
                }
            }
            // Scroll wheel switches sub-mode while chain is toggled on
            if (chainToggled && event instanceof InputEvent.MouseInputEvent) {
                handleSubModeScroll(state);
            }
        } else {
            // ===== Hold mode (default): key held activates, release deactivates =====
            if (holding) {
                if (risingEdge) {
                    startChain(state);
                }
                // Scroll wheel switches sub-mode while chain key is held
                if (event instanceof InputEvent.MouseInputEvent) {
                    handleSubModeScroll(state);
                }
            }
            if (!holding && wasHoldingChain) {
                stopChain();
            }
        }

        wasHoldingChain = holding;
    }

    private void startChain(MinerModeState state) {
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        // Sync mode to server BEFORE the chain-switcher packet so that when the server
        // receives the BreakEvent it already has the correct mode. Without this, the
        // server's Manager.minerModeState stays at its default (chain/basic) and ignores
        // whatever mode the client HUD is showing.
        syncModeToServer(state);
        EZMiner.network.network.sendToServer(new PacketKeyState(true));
        proxy.clientState.chainClientState.keyPressed = true;
        // NOTE: do NOT freeze here. The preview should start searching immediately so the
        // player sees the chain outline before breaking any blocks. The freeze() will be
        // triggered by PacketChainStateSync when inOperate transitions false → true (i.e.
        // when the first block is actually being mined on the server).
        // Sync config to server on activation
        EZMiner.network.network.sendToServer(new PacketMinerConfig(Config.buildClientMinerConfigForSync()));
        // Suppress InGame Info XML while EZMiner HUD is visible (if configured).
        // Only suppress when the HUD will actually be shown: isPreviewEnabled() gates
        // HudRenderer, so if the server has disabled preview the EZMiner HUD never
        // renders and InGame Info XML must not be hidden.
        if (Config.suppressIngameInfoHud && Config.isPreviewEnabled()) {
            IngameInfoBridge.hideHud();
        }
    }

    private void stopChain() {
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        EZMiner.network.network.sendToServer(new PacketKeyState(false));
        proxy.clientState.chainClientState.keyPressed = false;
        proxy.clientState.chainedBlockCount = 0;
        // Clear mine marks so they don't persist after the key is released.
        // On the next key press the server will re-send all known positions.
        proxy.clientState.clearMinesweeperMarks();
        proxy.clientState.clearSudokuFills();
        proxy.clientState.minesweeperNextProbeClientMs = 0L;
        proxy.clientState.sudokuNextProbeClientMs = 0L;
        proxy.clientState.prospectNextProbeClientMs = 0L;
        proxy.clientState.blockSwapResultCount = 0;
        proxy.clientState.blockSwapResultTimestamp = 0L;
        // Unfreeze preview: clear the frozen wireframe and allow the renderer to start a
        // fresh search when the player next aims at a block.
        proxy.minerRenderer.unfreeze();
        // Reset toggle so the next key press starts a new chain.
        // stopChain() is only ever called on explicit user key input, so resetting
        // chainToggled here is correct. When a chain ends naturally (ore exhausted)
        // the toggle intentionally stays on, allowing the player to immediately chain
        // another ore block without pressing the key again.
        chainToggled = false;
        // Restore InGame Info XML visibility when EZMiner HUD is dismissed.
        if (Config.suppressIngameInfoHud) {
            IngameInfoBridge.restoreHud();
        }
    }

    private void handleSubModeScroll(MinerModeState state) {
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        int dWheel = Mouse.getEventDWheel();
        if (dWheel != 0) {
            String subMode = (dWheel < 0) ? state.nextSubMode() : state.previousSubMode();
            syncModeToServer(state);
            proxy.clientState.chainClientState.mainMode = state.mainMode;
            proxy.clientState.chainClientState.subMode = state.currentSubModeIndex();
            MessageUtils.printSelfMessage(I18n.format("ezminer.message.subMode") + ": " + I18n.format(subMode));
        }
    }

    private void syncModeToServer(MinerModeState state) {
        EZMiner.network.network.sendToServer(
            new PacketChainModeSwitch(state.mainMode, state.blastMode, state.chainMode, state.specialMode));
    }

    /**
     * Blocks inventory hotbar slot scrolling via mouse wheel while the chain key is held,
     * so that scrolling is reserved for switching EZMiner sub-modes.
     *
     * <p>
     * The Forge {@link MouseEvent} fires once per LWJGL mouse event (before vanilla
     * processing) and is {@code @Cancelable}. Cancelling a scroll event here prevents
     * {@code Minecraft#runTick()} from calling {@code InventoryPlayer#changeCurrentItem()},
     * which effectively disables hotbar scroll.
     *
     * <p>
     * <strong>Important:</strong> Cancelling the {@code MouseEvent} also skips the
     * {@code FMLCommonHandler#fireMouseInput()} call later in the same loop iteration
     * (see {@code Minecraft#runTick()} line 1826), which means the {@link InputEvent.MouseInputEvent}
     * that normally triggers {@link #handleSubModeScroll} is never fired. To compensate,
     * this method directly invokes the sub-mode switching logic after cancelling so that
     * scrolling still switches EZMiner sub-modes.
     */
    @SubscribeEvent
    public void onMouseEvent(MouseEvent event) {
        if (!Config.blockScrollOnChainKey) return;
        if (event.dwheel == 0) return;

        // MouseEvent is posted by Minecraft.runTick regardless of mc.currentScreen, so without this
        // guard a wheel scroll inside the inventory / a chest / the config GUI advanced EZMiner's
        // sub-mode (and fought the GUI's own handleMouseInput) while the chain key was held.
        if (Minecraft.getMinecraft().currentScreen != null) return;

        // In toggle mode the chain key is not physically held, so we must check
        // the toggle state instead of KEY_CHAIN.getIsKeyPressed().
        final boolean chainActive;
        if (Config.chainActivationMode == 1) {
            chainActive = chainToggled;
        } else {
            chainActive = KEY_CHAIN.getIsKeyPressed();
        }
        if (!chainActive) return;

        // Cancel the vanilla MouseEvent to block inventory hotbar scroll.
        event.setCanceled(true);

        // The cancel above also skips fireMouseInput(), so handleSubModeScroll() in
        // onInput() will never see this scroll event. Trigger sub-mode switching here
        // directly so scrolling still changes EZMiner sub-modes while the chain key
        // is held.
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        handleSubModeScroll(proxy.clientState.minerModeState);
    }

    /**
     * Resets all chain-key state and clears any frozen preview when the client disconnects
     * from a server (or exits a single-player world).
     *
     * <p>
     * Without this, a frozen preview (set by the server {@code inOperate=true} packet) would
     * persist across sessions — the player would see a stale wireframe on the next login.
     * This is the client-side "lifecycle single-responsibility" guard required by Bug-R.
     */
    @SubscribeEvent
    public void onClientDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        ClientProxy proxy = (ClientProxy) EZMiner.proxy;
        proxy.clientState.lightGameNextSolveClientMs = 0L;
        proxy.clientState.chainClientState.keyPressed = false;
        proxy.clientState.chainClientState.inOperate = false;
        wasHoldingChain = false;
        chainToggled = false;
        proxy.clientState.clearMinesweeperMarks();
        proxy.clientState.clearSudokuFills();
        proxy.clientState.minesweeperNextProbeClientMs = 0L;
        proxy.clientState.sudokuNextProbeClientMs = 0L;
        proxy.clientState.prospectNextProbeClientMs = 0L;
        proxy.clientState.blockSwapResultCount = 0;
        proxy.clientState.blockSwapResultTimestamp = 0L;
        // Always unfreeze so no stale wireframe survives across sessions.
        proxy.minerRenderer.unfreeze();
        // Reset HUD config GUI flag in case the GUI was force-closed by disconnect.
        Config.hudConfigGuiOpen = false;
        Config.clearServerRuntimeOverridesAndReloadClient();
        // Always restore InGame Info XML visibility on disconnect, in case the chain key
        // was held or toggled when the player left the world.
        IngameInfoBridge.restoreHud();
    }

    public void registry() {
        ClientRegistry.registerKeyBinding(KEY_CHAIN);
        ClientRegistry.registerKeyBinding(KEY_MODE_SWITCH);
        ClientRegistry.registerKeyBinding(KEY_HUD_CONFIG);
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }
}
