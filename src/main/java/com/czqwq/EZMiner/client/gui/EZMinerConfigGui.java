package com.czqwq.EZMiner.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.czqwq.EZMiner.Config;
import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.client.gui.sync.ClientCapSyncTarget;
import com.czqwq.EZMiner.client.gui.validation.ConfigFieldRule;
import com.czqwq.EZMiner.client.gui.validation.FieldValidationStatus;
import com.czqwq.EZMiner.network.PacketMinerConfig;
import com.czqwq.EZMiner.network.PacketOpStatusRequest;
import com.czqwq.EZMiner.network.PacketReloadServerConfig;
import com.czqwq.EZMiner.network.PacketSaveServerConfig;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** In-game configuration GUI with scrollable content area. */
@SideOnly(Side.CLIENT)
public class EZMinerConfigGui extends GuiScreen {

    /** Screen to return to on close (mod list / mod options); {@code null} returns to the game HUD. */
    private final GuiScreen returnScreen;

    public EZMinerConfigGui() {
        this(null);
    }

    public EZMinerConfigGui(GuiScreen returnScreen) {
        this.returnScreen = returnScreen;
    }

    // ── Tab IDs ──────────────────────────────────────────────────────────────
    private static final int TAB_CLIENT = 0;
    private static final int TAB_SERVER = 1;

    // ── Button IDs ───────────────────────────────────────────────────────────
    private static final int BTN_TAB_CLIENT = 0;
    private static final int BTN_TAB_SERVER = 1;
    private static final int BTN_USE_PREVIEW = 2;
    private static final int BTN_USE_CHAIN_DONE_MSG = 3;
    private static final int BTN_CHAIN_ACTIVATION_MODE = 4;
    private static final int BTN_SUPPRESS_INGAME_INFO = 5;
    private static final int BTN_CLIENT_RELOAD = 6;
    private static final int BTN_CLIENT_SAVE = 7;
    private static final int BTN_SERVER_DROP_TO_PLAYER = 8;
    private static final int BTN_SERVER_USE_PREVIEW = 9;
    private static final int BTN_SERVER_RELOAD = 10;
    private static final int BTN_SERVER_SAVE = 11;
    private static final int BTN_CLOSE = 12;
    private static final int BTN_HUD_ANIM_STYLE = 13;
    private static final int BTN_RENDER_STYLE = 14;
    private static final int BTN_BLOCK_SCROLL_ON_CHAIN_KEY = 15;
    private static final int BTN_SMART_TOOL_SWITCH_ENABLED = 16;
    private static final int BTN_SMART_TOOL_SWITCH_ACTIVATION_MODE = 17;
    private static final int BTN_SERVER_DROP_IMMEDIATELY = 18;
    private static final int BTN_SERVER_ENABLE_CACHED_CHAIN = 19;
    private static final int BTN_SERVER_SUPPRESS_HODGEPODGE_WARNINGS = 20;
    private static final int BTN_SERVER_ENABLE_CHAIN_CHUNK_LOADING = 21;
    private static final int BTN_SERVER_USE_CHUNK_CACHED_HARVEST = 22;
    private static final int BTN_SERVER_CRAZY_MODE = 23;
    private static final int BTN_SERVER_STOP_ON_UNBREAKABLE = 24;
    private static final int BTN_SERVER_XP_DROP_MODE = 25;
    private static final int BTN_SERVER_MERGE_XP_ORBS = 26;
    private static final int BTN_SERVER_ENABLE_BLOCK_SWAP = 27;
    private static final int BTN_SERVER_FIRE_BREAK_EVENT = 28;
    private static final int BTN_SERVER_USE_DUAL_FRONTIER_BFS = 29;
    private static final int BTN_SERVER_USE_PRIMITIVE_VISITED_SET = 30;
    private static final int BTN_SERVER_ENABLE_CHAIN_WATCHDOG = 31;
    private static final int BTN_SERVER_ENABLE_DROP_FALLBACK_CHAIN = 32;
    private static final int BTN_SERVER_ENABLE_MAIN_THREAD_GUARD = 33;
    private static final int BTN_SERVER_ENABLE_BUDGET_DEADLINE = 34;
    private static final int BTN_SERVER_ENABLE_CONFIG_VALIDATION = 35;
    private static final int BTN_SERVER_ENABLE_SAFE_REFLECTION = 36;
    private static final int BTN_SERVER_ENABLE_TOOL_BREAK_HANDOFF = 37;
    private static final int BTN_SMART_TOOL_SWITCH_DURABILITY_SCORE = 38;
    private static final int BTN_SMART_TOOL_SWITCH_FULL_INVENTORY = 39;
    private static final int BTN_LOG_FUZZY_ENABLED = 40;
    private static final int BTN_SERVER_LOG_FUZZY_ENABLED = 41;
    private static final int BTN_OPEN_HUD_CONFIG = 42;
    private static final int BTN_SERVER_NOTIFY_NEIGHBORS = 43;
    private static final int BTN_CLIENT_SYNC_BASE = 100;

    // ── Layout constants ──────────────────────────────────────────────────────
    private static final int GUI_W = 290;
    /** Maximum GUI height before clamping to screen. */
    private static final int MAX_GUI_H = 358;
    private static final int LABEL_X = 10;
    private static final int FIELD_X = 162;
    private static final int FIELD_W = 100;
    private static final int FIELD_H = 14;
    /** Y (relative to guiTop) where scrollable content begins. */
    private static final int CONTENT_START_Y = 42;
    private static final int MAX_CONTENT_ROWS = 23; // Client tab row count
    /** Server tab row count (has more fields than client tab). */
    private static final int SERVER_CONTENT_ROWS = 52;
    private static final int ROW_H = 20;
    /** Extra vertical spacing added between lines when a label contains \n. */
    private static final int EXTRA_LINE_SPACING = 2;
    /** Gap after each section's last row for the section header. */
    private static final int SECTION_GAP = 18;
    /** Top padding inside the scrollable area for the first section header. */
    private static final int TOP_PAD = 12;
    private static final int ACTION_STRIP_H = 48;
    private static final int MIN_VIEWPORT_H = ROW_H * 3;
    private static final int SCROLLBAR_W = 4;
    /** Max label text width before auto-wrap — the label column ends at FIELD_X. */
    private static final int LABEL_MAX_WIDTH = FIELD_X - LABEL_X - 6;
    /** Gap between a numeric text field and its sync-to-server-max icon button. */
    private static final int SYNC_BTN_GAP = 4;
    /** Sync button size; matches {@link #FIELD_H} so the icon aligns with the field. */
    private static final int SYNC_BTN_SIZE = FIELD_H;
    /**
     * X (relative to guiLeft) of the sync buttons. Right edge lands at
     * {@code 266 + 14 = 280}, safely left of the scrollbar track at
     * {@code GUI_W - SCROLLBAR_W - 2 = 284} and inside the panel.
     */
    private static final int SYNC_BTN_X = FIELD_X + FIELD_W + SYNC_BTN_GAP;

    /** MC 1.7.10 lowercases ResourceLocation domain — must match assets/ezminer/. */
    private static final ResourceLocation SYNC_ICON = new ResourceLocation("ezminer", "textures/icons/reset.png");

    // ── Input validation (hover tooltip + red outline) ────────────────────────
    /** Tooltip border colour while the hovered input passes validation. */
    private static final int TOOLTIP_BORDER_VALID = 0xFF3FBF5F;
    /** Tooltip border colour while the hovered input fails validation. */
    private static final int TOOLTIP_BORDER_INVALID = 0xFFCC3333;
    /** Outline colour drawn around every invalid input field. */
    private static final int INVALID_OUTLINE_COLOR = 0xFFCC3333;
    /** Short alias of {@link ConfigFieldRule#NO_LIMIT}, keeps the rule table readable. */
    private static final int NO_LIMIT = ConfigFieldRule.NO_LIMIT;

    // ── Adaptive layout (computed in initGui) ─────────────────────────────────
    /** Actual panel height for the current screen. */
    private int guiH;
    /** Y of the action-button row, relative to guiTop. */
    private int actionBtnY;
    /** Top of scrollable viewport, in absolute screen Y. */
    private int viewportTop;
    /** Bottom of scrollable viewport (= top of action-button strip), in absolute screen Y. */
    private int viewportBottom;
    /** Height of the scrollable viewport in pixels. */
    private int viewportH;
    /** Total height of all content rows for the active tab. */
    private int totalContentH;

    // ── Scroll state ──────────────────────────────────────────────────────────
    /** Current scroll offset in pixels (0 = top). */
    private int scrollY = 0;

    // ── State ────────────────────────────────────────────────────────────────
    private int activeTab = TAB_CLIENT;
    private int guiLeft;
    private int guiTop;

    // ── Client tab text fields ────────────────────────────────────────────────
    private GuiTextField tfClientBigRadius;
    private GuiTextField tfClientBlockLimit;
    private GuiTextField tfClientSmallRadius;
    private GuiTextField tfClientTunnelWidth;
    private GuiTextField tfClientLogBigRadius;
    private GuiTextField tfClientLogBlockLimit;
    private GuiTextField tfPreviewBigRadius;
    private GuiTextField tfPreviewBlockLimit;

    // ── Server tab text fields ────────────────────────────────────────────────
    private GuiTextField tfServerBigRadius;
    private GuiTextField tfServerBlockLimit;
    private GuiTextField tfServerSmallRadius;
    private GuiTextField tfServerTunnelWidth;
    private GuiTextField tfServerLogBigRadius;
    private GuiTextField tfServerLogBlockLimit;
    private GuiTextField tfBreakPerTick;
    private GuiTextField tfCachedBreakPerTick;
    private GuiTextField tfSearchWorkerThreads;
    private GuiTextField tfAddExhaustion;
    private GuiTextField tfMinesweeperCooldown;
    private GuiTextField tfSudokuCooldown;
    private GuiTextField tfLightGameCooldown;
    private GuiTextField tfServerMaxPreviewRadius;
    private GuiTextField tfServerMaxPreviewLimit;
    private GuiTextField tfChainIdleTimeout;
    private GuiTextField tfChainIdleCountdown;
    private GuiTextField tfChainCooldownTicks;
    private GuiTextField tfClientBlockSwapRadius;
    private GuiTextField tfClientBlockSwapLimit;
    private GuiTextField tfPreferredTools;
    private GuiTextField tfServerBlockSwapRadius;
    private GuiTextField tfServerBlockSwapLimit;
    private GuiTextField tfSearchBudgetPerYield;
    private GuiTextField tfChainWatchdogTimeoutTicks;
    private GuiTextField tfToolBreakHandoffTimeoutTicks;
    private GuiTextField tfProspectProbeInterval;
    private GuiTextField tfProspectMaxScanRadius;
    private GuiTextField tfPlantRadius;
    private GuiTextField tfPlantMaxCount;
    private GuiTextField tfServerBlacklist;

    /** Validation rule per config text field, in hover-priority order (tab-tagged). */
    private final List<FieldRuleBinding> fieldRules = new ArrayList<>();

    // ── Toggle button references ──────────────────────────────────────────────
    private GuiButton btnUsePreview;
    private GuiButton btnUseChainDoneMsg;
    private GuiButton btnChainActivationMode;
    private GuiButton btnSuppressIngameInfo;
    private GuiButton btnHudAnimStyle;
    private GuiButton btnRenderStyle;
    private GuiButton btnBlockScrollOnChainKey;
    private GuiButton btnSmartToolSwitchEnabled;
    private GuiButton btnSmartToolSwitchActivationMode;
    private GuiButton btnSmartToolSwitchDurabilityScore;
    private GuiButton btnSmartToolSwitchFullInventory;
    private GuiButton btnServerDropToPlayer;
    private GuiButton btnServerDropImmediately;
    private GuiButton btnServerUsePreview;
    private GuiButton btnServerEnableCachedChain;
    private GuiButton btnServerSuppressHodgepodgeWarnings;
    private GuiButton btnServerEnableChainChunkLoading;
    private GuiButton btnServerUseChunkCachedHarvest;
    private GuiButton btnServerCrazyMode;
    private GuiButton btnServerStopOnUnbreakable;
    private GuiButton btnServerXPDropMode;
    private GuiButton btnServerMergeXPOrbs;
    private GuiButton btnServerEnableBlockSwap;
    private GuiButton btnServerFireBreakEvent;
    private GuiButton btnServerUseDualFrontierBfs;
    private GuiButton btnServerUsePrimitiveVisitedSet;
    private GuiButton btnServerEnableChainWatchdog;
    private GuiButton btnServerEnableDropFallbackChain;
    private GuiButton btnServerEnableMainThreadGuard;
    private GuiButton btnServerEnableBudgetDeadline;
    private GuiButton btnServerEnableConfigValidation;
    private GuiButton btnServerEnableSafeReflection;
    private GuiButton btnServerEnableToolBreakHandoff;
    private GuiButton btnLogFuzzyEnabled;
    private GuiButton btnServerLogFuzzyEnabled;
    private GuiButton btnServerNotifyNeighborsOnChainBreak;

    // ── GuiScreen overrides ───────────────────────────────────────────────────

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        // ── Panel sizing ──────────────────────────────────────────────────────
        // Reserve at least MIN_VIEWPORT_H for content + fixed header/footer.
        int minH = CONTENT_START_Y + MIN_VIEWPORT_H + ACTION_STRIP_H + 6;
        guiH = MathHelper.clamp_int(MAX_GUI_H, minH, height - 6);
        guiLeft = (width - GUI_W) / 2;
        guiTop = (height - guiH) / 2;

        actionBtnY = guiH - ACTION_STRIP_H + 10;
        viewportTop = guiTop + CONTENT_START_Y;
        // 14 px dead zone between scissor bottom and the action-button strip so
        // scrolled content never visually collides with the fixed Save/Apply row.
        viewportBottom = guiTop + actionBtnY - 14;
        viewportH = viewportBottom - viewportTop;

        // Reset scroll when GUI is (re)opened.
        scrollY = 0;
        buttonList.clear();

        // Synchronous OP check for single-player: the async PacketOpStatusRequest
        // may not arrive before the GUI renders, causing a one-open delay after
        // LAN-cheats-enable. Access the integrated server directly to get the
        // authoritative answer immediately.
        net.minecraft.server.integrated.IntegratedServer integratedServer = mc.getIntegratedServer();
        if (integratedServer != null) {
            net.minecraft.entity.player.EntityPlayerMP serverPlayer = integratedServer.getConfigurationManager()
                .func_152612_a(mc.thePlayer.getCommandSenderName());
            if (serverPlayer != null) {
                EZMiner.clientIsOp = com.czqwq.EZMiner.permission.OpPermissionChecker.isOp(serverPlayer);
            }
        }
        // Also fire the async request as a refresh signal for multiplayer and
        // future GUI opens (non-blocking; no server round-trip in single-player).
        EZMiner.network.network.sendToServer(new PacketOpStatusRequest());

        // ── Fixed: tab selector buttons ───────────────────────────────────────
        buttonList.add(
            new GuiButton(BTN_TAB_CLIENT, guiLeft + 4, guiTop + 18, 138, 18, I18n.format("ezminer.gui.tab.client")));
        if (EZMiner.clientIsOp) {
            buttonList.add(
                new GuiButton(
                    BTN_TAB_SERVER,
                    guiLeft + 148,
                    guiTop + 18,
                    138,
                    18,
                    I18n.format("ezminer.gui.tab.server")));
        }

        // Close button (top-right corner)
        buttonList.add(new GuiButton(BTN_CLOSE, guiLeft + GUI_W - 20, guiTop + 4, 16, 12, "X"));

        // ── Scrollable: client tab toggle buttons ─────────────────────────────
        // Multi-line labels use a compact two-column layout (label left, button
        // right) to avoid text overlapping the button background. Single-line
        // labels keep the full-width button that serves as both label and control.
        int bx = guiLeft + LABEL_X;
        int bw = GUI_W - 2 * LABEL_X - SCROLLBAR_W - 2;

        btnUsePreview = new GuiButton(
            BTN_USE_PREVIEW,
            bx,
            contentRowScreenY(9),
            bw,
            FIELD_H,
            boolLabel("ezminer.config.usePreview", Config.usePreview));
        buttonList.add(btnUsePreview);

        btnUseChainDoneMsg = new GuiButton(
            BTN_USE_CHAIN_DONE_MSG,
            bx,
            contentRowScreenY(10),
            bw,
            FIELD_H,
            boolLabel("ezminer.config.useChainDoneMessage", Config.useChainDoneMessage));
        buttonList.add(btnUseChainDoneMsg);

        btnChainActivationMode = new GuiButton(
            BTN_CHAIN_ACTIVATION_MODE,
            bx,
            contentRowScreenY(11),
            bw,
            FIELD_H,
            activationModeLabel());
        buttonList.add(btnChainActivationMode);

        btnSuppressIngameInfo = new GuiButton(
            BTN_SUPPRESS_INGAME_INFO,
            bx,
            contentRowScreenY(12),
            bw,
            FIELD_H,
            boolLabel("ezminer.config.suppressIngameInfoHud", Config.suppressIngameInfoHud));
        buttonList.add(btnSuppressIngameInfo);

        btnHudAnimStyle = new GuiButton(
            BTN_HUD_ANIM_STYLE,
            bx,
            contentRowScreenY(13),
            bw,
            FIELD_H,
            hudAnimStyleLabel());
        buttonList.add(btnHudAnimStyle);

        btnRenderStyle = new GuiButton(BTN_RENDER_STYLE, bx, contentRowScreenY(14), bw, FIELD_H, renderStyleLabel());
        buttonList.add(btnRenderStyle);

        btnBlockScrollOnChainKey = newOptionButton(
            BTN_BLOCK_SCROLL_ON_CHAIN_KEY,
            15,
            "ezminer.config.blockScrollOnChainKey",
            boolLabel("ezminer.config.blockScrollOnChainKey", Config.blockScrollOnChainKey),
            boolValue(Config.blockScrollOnChainKey));
        buttonList.add(btnBlockScrollOnChainKey);

        // Smart Tool Switch section
        btnSmartToolSwitchEnabled = newOptionButton(
            BTN_SMART_TOOL_SWITCH_ENABLED,
            16,
            "ezminer.config.smartToolSwitchEnabled",
            boolLabel("ezminer.config.smartToolSwitchEnabled", Config.smartToolSwitchEnabled),
            boolValue(Config.smartToolSwitchEnabled));
        buttonList.add(btnSmartToolSwitchEnabled);

        btnSmartToolSwitchActivationMode = newOptionButton(
            BTN_SMART_TOOL_SWITCH_ACTIVATION_MODE,
            17,
            "ezminer.config.smartToolSwitchActivationMode",
            smartToolSwitchActivationModeLabel(),
            smartToolSwitchActivationModeValue());
        buttonList.add(btnSmartToolSwitchActivationMode);

        btnSmartToolSwitchDurabilityScore = newOptionButton(
            BTN_SMART_TOOL_SWITCH_DURABILITY_SCORE,
            18,
            "ezminer.config.smartToolSwitchDurabilityScore",
            boolLabel("ezminer.config.smartToolSwitchDurabilityScore", Config.smartToolSwitchDurabilityScore),
            boolValue(Config.smartToolSwitchDurabilityScore));
        buttonList.add(btnSmartToolSwitchDurabilityScore);

        btnSmartToolSwitchFullInventory = newOptionButton(
            BTN_SMART_TOOL_SWITCH_FULL_INVENTORY,
            19,
            "ezminer.config.smartToolSwitchFullInventory",
            boolLabel("ezminer.config.smartToolSwitchFullInventory", Config.smartToolSwitchFullInventory),
            boolValue(Config.smartToolSwitchFullInventory));
        buttonList.add(btnSmartToolSwitchFullInventory);

        // Tree Felling section — fuzzy toggle (client tab)
        btnLogFuzzyEnabled = newOptionButton(
            BTN_LOG_FUZZY_ENABLED,
            6,
            "ezminer.config.logFuzzyEnabled",
            boolLabel("ezminer.config.logFuzzyEnabled", Config.logFuzzyEnabled),
            boolValue(Config.logFuzzyEnabled));
        buttonList.add(btnLogFuzzyEnabled);

        // ── Scrollable: per-field sync-to-server-max icon buttons (client tab) ─
        for (ClientCapSyncTarget target : ClientCapSyncTarget.values()) {
            buttonList.add(
                new TexturedButton(
                    BTN_CLIENT_SYNC_BASE + target.ordinal(),
                    guiLeft + SYNC_BTN_X,
                    contentRowScreenY(target.row()),
                    SYNC_BTN_SIZE,
                    SYNC_BTN_SIZE,
                    SYNC_ICON).setTooltip(I18n.format("ezminer.gui.syncToServerMax")));
        }

        // ── Fixed: client action buttons ──────────────────────────────────────
        buttonList.add(
            new GuiButton(
                BTN_CLIENT_RELOAD,
                guiLeft + 6,
                guiTop + actionBtnY,
                88,
                20,
                I18n.format("ezminer.gui.apply")));
        buttonList.add(
            new GuiButton(
                BTN_OPEN_HUD_CONFIG,
                guiLeft + 100,
                guiTop + actionBtnY,
                90,
                20,
                I18n.format("ezminer.gui.openHudConfig")));
        buttonList.add(
            new GuiButton(
                BTN_CLIENT_SAVE,
                guiLeft + 196,
                guiTop + actionBtnY,
                88,
                20,
                I18n.format("ezminer.gui.saveAndExit")));

        // ── Scrollable: server tab toggle buttons ─────────────────────────────
        if (EZMiner.clientIsOp) {
            btnServerDropToPlayer = newOptionButton(
                BTN_SERVER_DROP_TO_PLAYER,
                22,
                "ezminer.config.dropToPlayer",
                boolLabel("ezminer.config.dropToPlayer", Config.dropToPlayer),
                boolValue(Config.dropToPlayer));
            buttonList.add(btnServerDropToPlayer);

            btnServerDropImmediately = newOptionButton(
                BTN_SERVER_DROP_IMMEDIATELY,
                23,
                "ezminer.config.dropImmediately",
                boolLabel("ezminer.config.dropImmediately", Config.dropImmediately),
                boolValue(Config.dropImmediately));
            buttonList.add(btnServerDropImmediately);

            btnServerUsePreview = newOptionButton(
                BTN_SERVER_USE_PREVIEW,
                13,
                "ezminer.config.serverUsePreview",
                boolLabel("ezminer.config.serverUsePreview", Config.serverUsePreview),
                boolValue(Config.serverUsePreview));
            buttonList.add(btnServerUsePreview);

            btnServerEnableCachedChain = newOptionButton(
                BTN_SERVER_ENABLE_CACHED_CHAIN,
                14,
                "ezminer.config.enableCachedChain",
                boolLabel("ezminer.config.enableCachedChain", Config.enableCachedChain),
                boolValue(Config.enableCachedChain));
            buttonList.add(btnServerEnableCachedChain);

            btnServerSuppressHodgepodgeWarnings = newOptionButton(
                BTN_SERVER_SUPPRESS_HODGEPODGE_WARNINGS,
                49,
                "ezminer.config.suppressHodgepodgeWarnings",
                boolLabel("ezminer.config.suppressHodgepodgeWarnings", Config.suppressHodgepodgeWarnings),
                boolValue(Config.suppressHodgepodgeWarnings));
            buttonList.add(btnServerSuppressHodgepodgeWarnings);

            btnServerEnableChainChunkLoading = newOptionButton(
                BTN_SERVER_ENABLE_CHAIN_CHUNK_LOADING,
                15,
                "ezminer.config.enableChainChunkLoading",
                boolLabel("ezminer.config.enableChainChunkLoading", Config.enableChainChunkLoading),
                boolValue(Config.enableChainChunkLoading));
            buttonList.add(btnServerEnableChainChunkLoading);

            btnServerUseChunkCachedHarvest = newOptionButton(
                BTN_SERVER_USE_CHUNK_CACHED_HARVEST,
                16,
                "ezminer.config.useChunkCachedHarvest",
                boolLabel("ezminer.config.useChunkCachedHarvest", Config.useChunkCachedHarvest),
                boolValue(Config.useChunkCachedHarvest));
            buttonList.add(btnServerUseChunkCachedHarvest);

            btnServerCrazyMode = newOptionButton(
                BTN_SERVER_CRAZY_MODE,
                17,
                "ezminer.config.crazyMode",
                boolLabel("ezminer.config.crazyMode", Config.crazyMode),
                boolValue(Config.crazyMode));
            buttonList.add(btnServerCrazyMode);

            btnServerStopOnUnbreakable = newOptionButton(
                BTN_SERVER_STOP_ON_UNBREAKABLE,
                18,
                "ezminer.config.stopOnUnbreakable",
                boolLabel("ezminer.config.stopOnUnbreakable", Config.stopOnUnbreakable),
                boolValue(Config.stopOnUnbreakable));
            buttonList.add(btnServerStopOnUnbreakable);

            btnServerXPDropMode = newOptionButton(
                BTN_SERVER_XP_DROP_MODE,
                25,
                "ezminer.config.xpDropMode",
                xpDropModeLabel(),
                xpDropModeValue());
            buttonList.add(btnServerXPDropMode);

            btnServerMergeXPOrbs = newOptionButton(
                BTN_SERVER_MERGE_XP_ORBS,
                26,
                "ezminer.config.mergeXPOrbs",
                boolLabel("ezminer.config.mergeXPOrbs", Config.mergeXPOrbs),
                boolValue(Config.mergeXPOrbs));
            buttonList.add(btnServerMergeXPOrbs);

            btnServerFireBreakEvent = newOptionButton(
                BTN_SERVER_FIRE_BREAK_EVENT,
                50,
                "ezminer.config.fireBreakEvent",
                boolLabel("ezminer.config.fireBreakEvent", Config.fireBreakEvent),
                boolValue(Config.fireBreakEvent));
            buttonList.add(btnServerFireBreakEvent);

            btnServerEnableBlockSwap = newOptionButton(
                BTN_SERVER_ENABLE_BLOCK_SWAP,
                30,
                "ezminer.config.enableBlockSwapMode",
                boolLabel("ezminer.config.enableBlockSwapMode", Config.enableBlockSwapMode),
                boolValue(Config.enableBlockSwapMode));
            buttonList.add(btnServerEnableBlockSwap);

            // Performance section (values synced from the server via PacketServerConfig)
            btnServerUseDualFrontierBfs = newOptionButton(
                BTN_SERVER_USE_DUAL_FRONTIER_BFS,
                39,
                "ezminer.config.useDualFrontierBfs",
                boolLabel("ezminer.config.useDualFrontierBfs", Config.useDualFrontierBfs),
                boolValue(Config.useDualFrontierBfs));
            buttonList.add(btnServerUseDualFrontierBfs);

            btnServerUsePrimitiveVisitedSet = newOptionButton(
                BTN_SERVER_USE_PRIMITIVE_VISITED_SET,
                40,
                "ezminer.config.usePrimitiveVisitedSet",
                boolLabel("ezminer.config.usePrimitiveVisitedSet", Config.usePrimitiveVisitedSet),
                boolValue(Config.usePrimitiveVisitedSet));
            buttonList.add(btnServerUsePrimitiveVisitedSet);

            // Stability section
            btnServerEnableChainWatchdog = newOptionButton(
                BTN_SERVER_ENABLE_CHAIN_WATCHDOG,
                41,
                "ezminer.config.enableChainWatchdog",
                boolLabel("ezminer.config.enableChainWatchdog", Config.enableChainWatchdog),
                boolValue(Config.enableChainWatchdog));
            buttonList.add(btnServerEnableChainWatchdog);

            btnServerEnableDropFallbackChain = newOptionButton(
                BTN_SERVER_ENABLE_DROP_FALLBACK_CHAIN,
                27,
                "ezminer.config.enableDropFallbackChain",
                boolLabel("ezminer.config.enableDropFallbackChain", Config.enableDropFallbackChain),
                boolValue(Config.enableDropFallbackChain));
            buttonList.add(btnServerEnableDropFallbackChain);

            btnServerEnableMainThreadGuard = newOptionButton(
                BTN_SERVER_ENABLE_MAIN_THREAD_GUARD,
                42,
                "ezminer.config.enableMainThreadGuard",
                boolLabel("ezminer.config.enableMainThreadGuard", Config.enableMainThreadGuard),
                boolValue(Config.enableMainThreadGuard));
            buttonList.add(btnServerEnableMainThreadGuard);

            btnServerEnableBudgetDeadline = newOptionButton(
                BTN_SERVER_ENABLE_BUDGET_DEADLINE,
                43,
                "ezminer.config.enableBudgetDeadline",
                boolLabel("ezminer.config.enableBudgetDeadline", Config.enableBudgetDeadline),
                boolValue(Config.enableBudgetDeadline));
            buttonList.add(btnServerEnableBudgetDeadline);

            btnServerEnableConfigValidation = newOptionButton(
                BTN_SERVER_ENABLE_CONFIG_VALIDATION,
                44,
                "ezminer.config.enableConfigValidation",
                boolLabel("ezminer.config.enableConfigValidation", Config.enableConfigValidation),
                boolValue(Config.enableConfigValidation));
            buttonList.add(btnServerEnableConfigValidation);

            btnServerEnableSafeReflection = newOptionButton(
                BTN_SERVER_ENABLE_SAFE_REFLECTION,
                45,
                "ezminer.config.enableSafeReflection",
                boolLabel("ezminer.config.enableSafeReflection", Config.enableSafeReflection),
                boolValue(Config.enableSafeReflection));
            buttonList.add(btnServerEnableSafeReflection);

            // Tool Break Handoff
            btnServerEnableToolBreakHandoff = newOptionButton(
                BTN_SERVER_ENABLE_TOOL_BREAK_HANDOFF,
                47,
                "ezminer.config.toolBreakHandoff",
                boolLabel("ezminer.config.toolBreakHandoff", Config.enableToolBreakHandoff),
                boolValue(Config.enableToolBreakHandoff));
            buttonList.add(btnServerEnableToolBreakHandoff);

            // Tree Felling section — fuzzy toggle (server tab)
            btnServerLogFuzzyEnabled = newOptionButton(
                BTN_SERVER_LOG_FUZZY_ENABLED,
                6,
                "ezminer.config.logFuzzyEnabled",
                boolLabel("ezminer.config.logFuzzyEnabled", Config.logFuzzyEnabled),
                boolValue(Config.logFuzzyEnabled));
            buttonList.add(btnServerLogFuzzyEnabled);

            // System section — notify neighbours of mined blocks (fixes floating
            // water/sand/grass; a performance cost, default off).
            btnServerNotifyNeighborsOnChainBreak = newOptionButton(
                BTN_SERVER_NOTIFY_NEIGHBORS,
                51,
                "ezminer.config.notifyNeighborsOnChainBreak",
                boolLabel("ezminer.config.notifyNeighborsOnChainBreak", Config.notifyNeighborsOnChainBreak),
                boolValue(Config.notifyNeighborsOnChainBreak));
            buttonList.add(btnServerNotifyNeighborsOnChainBreak);

            // Fixed: server action buttons
            buttonList.add(
                new GuiButton(
                    BTN_SERVER_RELOAD,
                    guiLeft + 6,
                    guiTop + actionBtnY,
                    134,
                    20,
                    I18n.format("ezminer.gui.reload.server")));
            buttonList.add(
                new GuiButton(
                    BTN_SERVER_SAVE,
                    guiLeft + 150,
                    guiTop + actionBtnY,
                    134,
                    20,
                    I18n.format("ezminer.gui.save")));
        }

        // ── Text fields ───────────────────────────────────────────────────────
        initClientFields();
        if (EZMiner.clientIsOp) {
            initServerFields();
        }
        initFieldRules();

        recalcTotalContentH();
        updateTabVisibility();
        // Centre the controls in their rows on the FIRST frame too. initClientFields/
        // initServerFields place fields at the row TOP (contentRowScreenY), while
        // updateScrolledPositions uses the row CENTRE (getControlY); without this call the
        // first open is drawn misaligned (up to ~27px on multi-line rows) and then "jumps" as
        // soon as the wheel or a tab button is touched.
        updateScrolledPositions();
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int delta = wheel > 0 ? -ROW_H : ROW_H;
            scrollY = MathHelper.clamp_int(scrollY + delta, 0, maxScroll());
            updateScrolledPositions();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        // Outer shadow / panel
        drawRect(guiLeft - 1, guiTop - 1, guiLeft + GUI_W + 1, guiTop + guiH + 1, 0x88000000);
        drawRect(guiLeft, guiTop, guiLeft + GUI_W, guiTop + guiH, 0xCC000000);
        drawRect(guiLeft + 1, guiTop + 1, guiLeft + GUI_W - 1, guiTop + guiH - 1, 0xFF1A1A2E);
        // Top accent line
        drawRect(guiLeft + 1, guiTop + 1, guiLeft + GUI_W - 1, guiTop + 3, 0xFF4466CC);
        // Title
        drawCenteredString(
            mc.fontRenderer,
            "§b[EZMiner] §f" + I18n.format("ezminer.gui.title"),
            guiLeft + GUI_W / 2,
            guiTop + 6,
            0xFFFFFF);
        // Tab divider
        drawRect(guiLeft + 2, guiTop + 36, guiLeft + GUI_W - 2, guiTop + 37, 0xFF4455AA);
        // Action-strip divider
        drawRect(guiLeft + 2, guiTop + actionBtnY - 6, guiLeft + GUI_W - 2, guiTop + actionBtnY - 5, 0xFF333355);

        // ── Viewport clipping ─────────────────────────────────────────────────
        enableScissor(guiLeft + 1, viewportTop, GUI_W - 2, viewportH);

        if (activeTab == TAB_CLIENT) {
            drawClientTab();
        } else {
            drawServerTab();
        }
        // Red outline around invalid inputs — drawn inside the scissor region so it is
        // clipped to the viewport like the fields themselves.
        drawInvalidFieldOutlines();

        GL11.glDisable(GL11.GL_SCISSOR_TEST);

        // ── Scrollbar ────────────────────────────────────────────────────────
        drawScrollbar();

        // Draw fixed buttons and everything else (outside scissor)
        super.drawScreen(mouseX, mouseY, partialTicks);

        // Hover tooltips for icon buttons — drawn last so they overlay the panel.
        drawButtonTooltips(mouseX, mouseY);
        drawFieldValidationTooltip(mouseX, mouseY);
    }

    /** Renders the tooltip of the hovered icon button, if any. */
    private void drawButtonTooltips(int mouseX, int mouseY) {
        for (Object obj : buttonList) {
            if (!(obj instanceof TexturedButton)) continue;
            TexturedButton btn = (TexturedButton) obj;
            if (btn.getTooltip() != null && btn.isHovered(mouseX, mouseY)) {
                GuiTooltipRenderer.render(mc.fontRenderer, btn.getTooltip(), mouseX, mouseY, width, height);
                return;
            }
        }
    }

    /**
     * Renders the validation tooltip of the hovered config input field. Scrolling moves
     * {@code yPosition} with the row, so the hover rect stays in sync automatically.
     */
    private void drawFieldValidationTooltip(int mouseX, int mouseY) {
        FieldRuleBinding hovered = hoveredFieldRule(mouseX, mouseY);
        if (hovered == null) return;
        String text = hovered.field.getText();
        FieldValidationStatus status = hovered.rule.status(text);
        GuiTooltipRenderer.render(
            mc.fontRenderer,
            hovered.rule.tooltip(status),
            mouseX,
            mouseY,
            width,
            height,
            status.isValid() ? TOOLTIP_BORDER_VALID : TOOLTIP_BORDER_INVALID);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case BTN_TAB_CLIENT:
                activeTab = TAB_CLIENT;
                scrollY = 0;
                recalcTotalContentH();
                updateTabVisibility();
                updateScrolledPositions();
                break;
            case BTN_TAB_SERVER:
                activeTab = TAB_SERVER;
                scrollY = 0;
                recalcTotalContentH();
                updateTabVisibility();
                updateScrolledPositions();
                break;
            case BTN_CLOSE:
                close();
                break;

            case BTN_USE_PREVIEW:
                Config.usePreview = !Config.usePreview;
                btnUsePreview.displayString = boolLabel("ezminer.config.usePreview", Config.usePreview);
                break;
            case BTN_USE_CHAIN_DONE_MSG:
                Config.useChainDoneMessage = !Config.useChainDoneMessage;
                btnUseChainDoneMsg.displayString = boolLabel(
                    "ezminer.config.useChainDoneMessage",
                    Config.useChainDoneMessage);
                break;
            case BTN_CHAIN_ACTIVATION_MODE:
                Config.chainActivationMode = 1 - Config.chainActivationMode;
                btnChainActivationMode.displayString = activationModeLabel();
                break;
            case BTN_SUPPRESS_INGAME_INFO:
                Config.suppressIngameInfoHud = !Config.suppressIngameInfoHud;
                btnSuppressIngameInfo.displayString = boolLabel(
                    "ezminer.config.suppressIngameInfoHud",
                    Config.suppressIngameInfoHud);
                break;
            case BTN_HUD_ANIM_STYLE:
                Config.hudAnimationStyle = (Config.hudAnimationStyle + 1) % 3;
                btnHudAnimStyle.displayString = hudAnimStyleLabel();
                break;
            case BTN_RENDER_STYLE:
                // Cycle: 0→1→2→3→4→0 …
                Config.renderStyle = (Config.renderStyle + 1) % 5;
                btnRenderStyle.displayString = renderStyleLabel();
                break;

            case BTN_BLOCK_SCROLL_ON_CHAIN_KEY:
                Config.blockScrollOnChainKey = !Config.blockScrollOnChainKey;
                btnBlockScrollOnChainKey.displayString = boolDisplayText(
                    "ezminer.config.blockScrollOnChainKey",
                    Config.blockScrollOnChainKey);
                break;
            case BTN_SMART_TOOL_SWITCH_ENABLED:
                Config.smartToolSwitchEnabled = !Config.smartToolSwitchEnabled;
                btnSmartToolSwitchEnabled.displayString = boolDisplayText(
                    "ezminer.config.smartToolSwitchEnabled",
                    Config.smartToolSwitchEnabled);
                break;
            case BTN_SMART_TOOL_SWITCH_ACTIVATION_MODE:
                Config.smartToolSwitchActivationMode = 1 - Config.smartToolSwitchActivationMode;
                btnSmartToolSwitchActivationMode.displayString = smartToolSwitchActivationModeLabel();
                break;
            case BTN_SMART_TOOL_SWITCH_DURABILITY_SCORE:
                Config.smartToolSwitchDurabilityScore = !Config.smartToolSwitchDurabilityScore;
                btnSmartToolSwitchDurabilityScore.displayString = boolDisplayText(
                    "ezminer.config.smartToolSwitchDurabilityScore",
                    Config.smartToolSwitchDurabilityScore);
                break;
            case BTN_SMART_TOOL_SWITCH_FULL_INVENTORY:
                Config.smartToolSwitchFullInventory = !Config.smartToolSwitchFullInventory;
                btnSmartToolSwitchFullInventory.displayString = boolDisplayText(
                    "ezminer.config.smartToolSwitchFullInventory",
                    Config.smartToolSwitchFullInventory);
                break;
            case BTN_LOG_FUZZY_ENABLED:
                Config.logFuzzyEnabled = !Config.logFuzzyEnabled;
                btnLogFuzzyEnabled.displayString = boolDisplayText(
                    "ezminer.config.logFuzzyEnabled",
                    Config.logFuzzyEnabled);
                break;

            case BTN_OPEN_HUD_CONFIG:
                // Open the HUD drag-to-reposition overlay. The config GUI stays
                // open in the background so the player can see both the current
                // config values and the live HUD position at the same time.
                HudConfigGui.open();
                break;
            case BTN_CLIENT_RELOAD:
                applyAndSaveClientConfig();
                break;
            case BTN_CLIENT_SAVE:
                applyAndSaveClientConfig();
                close();
                break;

            case BTN_SERVER_DROP_TO_PLAYER:
                Config.dropToPlayer = !Config.dropToPlayer;
                btnServerDropToPlayer.displayString = boolDisplayText(
                    "ezminer.config.dropToPlayer",
                    Config.dropToPlayer);
                break;
            case BTN_SERVER_DROP_IMMEDIATELY:
                Config.dropImmediately = !Config.dropImmediately;
                btnServerDropImmediately.displayString = boolDisplayText(
                    "ezminer.config.dropImmediately",
                    Config.dropImmediately);
                break;
            case BTN_SERVER_USE_PREVIEW:
                Config.serverUsePreview = !Config.serverUsePreview;
                btnServerUsePreview.displayString = boolDisplayText(
                    "ezminer.config.serverUsePreview",
                    Config.serverUsePreview);
                break;
            case BTN_SERVER_ENABLE_CACHED_CHAIN:
                Config.enableCachedChain = !Config.enableCachedChain;
                btnServerEnableCachedChain.displayString = boolDisplayText(
                    "ezminer.config.enableCachedChain",
                    Config.enableCachedChain);
                break;
            case BTN_SERVER_SUPPRESS_HODGEPODGE_WARNINGS:
                Config.suppressHodgepodgeWarnings = !Config.suppressHodgepodgeWarnings;
                btnServerSuppressHodgepodgeWarnings.displayString = boolDisplayText(
                    "ezminer.config.suppressHodgepodgeWarnings",
                    Config.suppressHodgepodgeWarnings);
                break;
            case BTN_SERVER_ENABLE_CHAIN_CHUNK_LOADING:
                Config.enableChainChunkLoading = !Config.enableChainChunkLoading;
                btnServerEnableChainChunkLoading.displayString = boolDisplayText(
                    "ezminer.config.enableChainChunkLoading",
                    Config.enableChainChunkLoading);
                break;
            case BTN_SERVER_USE_CHUNK_CACHED_HARVEST:
                Config.useChunkCachedHarvest = !Config.useChunkCachedHarvest;
                btnServerUseChunkCachedHarvest.displayString = boolDisplayText(
                    "ezminer.config.useChunkCachedHarvest",
                    Config.useChunkCachedHarvest);
                break;
            case BTN_SERVER_CRAZY_MODE:
                Config.crazyMode = !Config.crazyMode;
                btnServerCrazyMode.displayString = boolDisplayText("ezminer.config.crazyMode", Config.crazyMode);
                break;
            case BTN_SERVER_STOP_ON_UNBREAKABLE:
                Config.stopOnUnbreakable = !Config.stopOnUnbreakable;
                btnServerStopOnUnbreakable.displayString = boolDisplayText(
                    "ezminer.config.stopOnUnbreakable",
                    Config.stopOnUnbreakable);
                break;
            case BTN_SERVER_XP_DROP_MODE:
                Config.xpDropMode = 1 - Config.xpDropMode;
                btnServerXPDropMode.displayString = xpDropModeDisplayText();
                break;
            case BTN_SERVER_MERGE_XP_ORBS:
                Config.mergeXPOrbs = !Config.mergeXPOrbs;
                btnServerMergeXPOrbs.displayString = boolDisplayText("ezminer.config.mergeXPOrbs", Config.mergeXPOrbs);
                break;
            case BTN_SERVER_ENABLE_BLOCK_SWAP:
                Config.enableBlockSwapMode = !Config.enableBlockSwapMode;
                btnServerEnableBlockSwap.displayString = boolDisplayText(
                    "ezminer.config.enableBlockSwapMode",
                    Config.enableBlockSwapMode);
                break;
            case BTN_SERVER_FIRE_BREAK_EVENT:
                Config.fireBreakEvent = !Config.fireBreakEvent;
                btnServerFireBreakEvent.displayString = boolDisplayText(
                    "ezminer.config.fireBreakEvent",
                    Config.fireBreakEvent);
                break;

            case BTN_SERVER_USE_DUAL_FRONTIER_BFS:
                Config.useDualFrontierBfs = !Config.useDualFrontierBfs;
                btnServerUseDualFrontierBfs.displayString = boolDisplayText(
                    "ezminer.config.useDualFrontierBfs",
                    Config.useDualFrontierBfs);
                break;
            case BTN_SERVER_USE_PRIMITIVE_VISITED_SET:
                Config.usePrimitiveVisitedSet = !Config.usePrimitiveVisitedSet;
                btnServerUsePrimitiveVisitedSet.displayString = boolDisplayText(
                    "ezminer.config.usePrimitiveVisitedSet",
                    Config.usePrimitiveVisitedSet);
                break;
            case BTN_SERVER_ENABLE_CHAIN_WATCHDOG:
                Config.enableChainWatchdog = !Config.enableChainWatchdog;
                btnServerEnableChainWatchdog.displayString = boolDisplayText(
                    "ezminer.config.enableChainWatchdog",
                    Config.enableChainWatchdog);
                break;
            case BTN_SERVER_ENABLE_DROP_FALLBACK_CHAIN:
                Config.enableDropFallbackChain = !Config.enableDropFallbackChain;
                btnServerEnableDropFallbackChain.displayString = boolDisplayText(
                    "ezminer.config.enableDropFallbackChain",
                    Config.enableDropFallbackChain);
                break;
            case BTN_SERVER_ENABLE_MAIN_THREAD_GUARD:
                Config.enableMainThreadGuard = !Config.enableMainThreadGuard;
                btnServerEnableMainThreadGuard.displayString = boolDisplayText(
                    "ezminer.config.enableMainThreadGuard",
                    Config.enableMainThreadGuard);
                break;
            case BTN_SERVER_ENABLE_BUDGET_DEADLINE:
                Config.enableBudgetDeadline = !Config.enableBudgetDeadline;
                btnServerEnableBudgetDeadline.displayString = boolDisplayText(
                    "ezminer.config.enableBudgetDeadline",
                    Config.enableBudgetDeadline);
                break;
            case BTN_SERVER_ENABLE_CONFIG_VALIDATION:
                Config.enableConfigValidation = !Config.enableConfigValidation;
                btnServerEnableConfigValidation.displayString = boolDisplayText(
                    "ezminer.config.enableConfigValidation",
                    Config.enableConfigValidation);
                break;
            case BTN_SERVER_ENABLE_SAFE_REFLECTION:
                Config.enableSafeReflection = !Config.enableSafeReflection;
                btnServerEnableSafeReflection.displayString = boolDisplayText(
                    "ezminer.config.enableSafeReflection",
                    Config.enableSafeReflection);
                break;
            case BTN_SERVER_ENABLE_TOOL_BREAK_HANDOFF:
                Config.enableToolBreakHandoff = !Config.enableToolBreakHandoff;
                btnServerEnableToolBreakHandoff.displayString = boolDisplayText(
                    "ezminer.config.toolBreakHandoff",
                    Config.enableToolBreakHandoff);
                break;
            case BTN_SERVER_LOG_FUZZY_ENABLED:
                Config.logFuzzyEnabled = !Config.logFuzzyEnabled;
                btnServerLogFuzzyEnabled.displayString = boolDisplayText(
                    "ezminer.config.logFuzzyEnabled",
                    Config.logFuzzyEnabled);
                break;
            case BTN_SERVER_NOTIFY_NEIGHBORS:
                Config.notifyNeighborsOnChainBreak = !Config.notifyNeighborsOnChainBreak;
                btnServerNotifyNeighborsOnChainBreak.displayString = boolDisplayText(
                    "ezminer.config.notifyNeighborsOnChainBreak",
                    Config.notifyNeighborsOnChainBreak);
                break;

            case BTN_SERVER_RELOAD:
                EZMiner.network.network.sendToServer(new PacketReloadServerConfig());
                break;
            case BTN_SERVER_SAVE:
                applyAndSaveServerConfig();
                break;

            default:
                if (isClientSyncButton(button.id)) {
                    onClientSyncClicked(ClientCapSyncTarget.values()[button.id - BTN_CLIENT_SYNC_BASE]);
                }
                break;
        }
    }

    /**
     * Right-click (反选) on an option toggle button. Boolean switches and 2-state
     * cycles are direction-agnostic — right-click toggles exactly like left-click.
     * Multi-state cycles (HUD animation style, render style) step backwards.
     *
     * @return {@code true} if the click landed on a button and was consumed
     */
    private boolean handleRightClickToggle(int x, int y) {
        for (Object obj : buttonList) {
            GuiButton btn = (GuiButton) obj;
            if (!btn.enabled || !btn.visible) continue;
            if (x >= btn.xPosition && x < btn.xPosition + btn.width
                && y >= btn.yPosition
                && y < btn.yPosition + btn.height) {
                if (isToggleButton(btn.id)) {
                    onRightClickToggle(btn);
                }
                return true; // any button consumes the right-click
            }
        }
        return false;
    }

    /** Backward-cycle handling for a right-clicked toggle button. */
    private void onRightClickToggle(GuiButton button) {
        switch (button.id) {
            case BTN_HUD_ANIM_STYLE:
                Config.hudAnimationStyle = (Config.hudAnimationStyle + 2) % 3; // -1 ≡ +2 mod 3
                btnHudAnimStyle.displayString = hudAnimStyleLabel();
                break;
            case BTN_RENDER_STYLE:
                Config.renderStyle = (Config.renderStyle + 4) % 5; // -1 ≡ +4 mod 5
                btnRenderStyle.displayString = renderStyleLabel();
                break;
            default:
                // Booleans and 2-state cycles: identical to the left-click action.
                actionPerformed(button);
                break;
        }
    }

    /** True for option toggle buttons; tabs, action buttons and sync icons are excluded. */
    private boolean isToggleButton(int id) {
        return id != BTN_TAB_CLIENT && id != BTN_TAB_SERVER
            && id != BTN_CLOSE
            && id != BTN_OPEN_HUD_CONFIG
            && id != BTN_CLIENT_RELOAD
            && id != BTN_CLIENT_SAVE
            && id != BTN_SERVER_RELOAD
            && id != BTN_SERVER_SAVE
            && !isClientSyncButton(id);
    }

    @Override
    protected void mouseClicked(int x, int y, int mouseButton) {
        // Right-click on an option toggle button cycles backwards (反选). GuiButton
        // only handles left-click, so the hit-test is done here.
        if (mouseButton == 1 && handleRightClickToggle(x, y)) {
            return; // consumed — don't also focus a text field underneath
        }
        super.mouseClicked(x, y, mouseButton);
        // Only forward clicks that land inside the scrollable viewport.
        if (y < viewportTop || y >= viewportBottom) return;
        if (activeTab == TAB_CLIENT) {
            tfClientBigRadius.mouseClicked(x, y, mouseButton);
            tfClientBlockLimit.mouseClicked(x, y, mouseButton);
            tfClientSmallRadius.mouseClicked(x, y, mouseButton);
            tfClientTunnelWidth.mouseClicked(x, y, mouseButton);
            tfClientLogBigRadius.mouseClicked(x, y, mouseButton);
            tfClientLogBlockLimit.mouseClicked(x, y, mouseButton);
            tfPreviewBigRadius.mouseClicked(x, y, mouseButton);
            tfPreviewBlockLimit.mouseClicked(x, y, mouseButton);
            tfClientBlockSwapRadius.mouseClicked(x, y, mouseButton);
            tfClientBlockSwapLimit.mouseClicked(x, y, mouseButton);
            tfPreferredTools.mouseClicked(x, y, mouseButton);
        } else if (activeTab == TAB_SERVER && EZMiner.clientIsOp) {
            tfServerBigRadius.mouseClicked(x, y, mouseButton);
            tfServerBlockLimit.mouseClicked(x, y, mouseButton);
            tfServerSmallRadius.mouseClicked(x, y, mouseButton);
            tfServerTunnelWidth.mouseClicked(x, y, mouseButton);
            tfServerLogBigRadius.mouseClicked(x, y, mouseButton);
            tfServerLogBlockLimit.mouseClicked(x, y, mouseButton);
            tfBreakPerTick.mouseClicked(x, y, mouseButton);
            tfCachedBreakPerTick.mouseClicked(x, y, mouseButton);
            tfSearchWorkerThreads.mouseClicked(x, y, mouseButton);
            tfAddExhaustion.mouseClicked(x, y, mouseButton);
            tfMinesweeperCooldown.mouseClicked(x, y, mouseButton);
            tfSudokuCooldown.mouseClicked(x, y, mouseButton);
            tfLightGameCooldown.mouseClicked(x, y, mouseButton);
            tfServerMaxPreviewRadius.mouseClicked(x, y, mouseButton);
            tfServerMaxPreviewLimit.mouseClicked(x, y, mouseButton);
            tfChainIdleTimeout.mouseClicked(x, y, mouseButton);
            tfChainIdleCountdown.mouseClicked(x, y, mouseButton);
            tfChainCooldownTicks.mouseClicked(x, y, mouseButton);
            tfServerBlacklist.mouseClicked(x, y, mouseButton);
            tfServerBlockSwapRadius.mouseClicked(x, y, mouseButton);
            tfServerBlockSwapLimit.mouseClicked(x, y, mouseButton);
            tfSearchBudgetPerYield.mouseClicked(x, y, mouseButton);
            tfChainWatchdogTimeoutTicks.mouseClicked(x, y, mouseButton);
            tfToolBreakHandoffTimeoutTicks.mouseClicked(x, y, mouseButton);
            tfProspectProbeInterval.mouseClicked(x, y, mouseButton);
            tfProspectMaxScanRadius.mouseClicked(x, y, mouseButton);
            tfPlantRadius.mouseClicked(x, y, mouseButton);
            tfPlantMaxCount.mouseClicked(x, y, mouseButton);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            close();
            return;
        }
        if (activeTab == TAB_CLIENT) {
            tfClientBigRadius.textboxKeyTyped(typedChar, keyCode);
            tfClientBlockLimit.textboxKeyTyped(typedChar, keyCode);
            tfClientSmallRadius.textboxKeyTyped(typedChar, keyCode);
            tfClientTunnelWidth.textboxKeyTyped(typedChar, keyCode);
            tfClientLogBigRadius.textboxKeyTyped(typedChar, keyCode);
            tfClientLogBlockLimit.textboxKeyTyped(typedChar, keyCode);
            tfPreviewBigRadius.textboxKeyTyped(typedChar, keyCode);
            tfPreviewBlockLimit.textboxKeyTyped(typedChar, keyCode);
            tfClientBlockSwapRadius.textboxKeyTyped(typedChar, keyCode);
            tfClientBlockSwapLimit.textboxKeyTyped(typedChar, keyCode);
            tfPreferredTools.textboxKeyTyped(typedChar, keyCode);
        } else if (activeTab == TAB_SERVER && EZMiner.clientIsOp) {
            tfServerBigRadius.textboxKeyTyped(typedChar, keyCode);
            tfServerBlockLimit.textboxKeyTyped(typedChar, keyCode);
            tfServerSmallRadius.textboxKeyTyped(typedChar, keyCode);
            tfServerTunnelWidth.textboxKeyTyped(typedChar, keyCode);
            tfServerLogBigRadius.textboxKeyTyped(typedChar, keyCode);
            tfServerLogBlockLimit.textboxKeyTyped(typedChar, keyCode);
            tfBreakPerTick.textboxKeyTyped(typedChar, keyCode);
            tfCachedBreakPerTick.textboxKeyTyped(typedChar, keyCode);
            tfSearchWorkerThreads.textboxKeyTyped(typedChar, keyCode);
            tfAddExhaustion.textboxKeyTyped(typedChar, keyCode);
            tfMinesweeperCooldown.textboxKeyTyped(typedChar, keyCode);
            tfSudokuCooldown.textboxKeyTyped(typedChar, keyCode);
            tfLightGameCooldown.textboxKeyTyped(typedChar, keyCode);
            tfServerMaxPreviewRadius.textboxKeyTyped(typedChar, keyCode);
            tfServerMaxPreviewLimit.textboxKeyTyped(typedChar, keyCode);
            tfChainIdleTimeout.textboxKeyTyped(typedChar, keyCode);
            tfChainIdleCountdown.textboxKeyTyped(typedChar, keyCode);
            tfChainCooldownTicks.textboxKeyTyped(typedChar, keyCode);
            tfServerBlacklist.textboxKeyTyped(typedChar, keyCode);
            tfServerBlockSwapRadius.textboxKeyTyped(typedChar, keyCode);
            tfServerBlockSwapLimit.textboxKeyTyped(typedChar, keyCode);
            tfProspectProbeInterval.textboxKeyTyped(typedChar, keyCode);
            tfProspectMaxScanRadius.textboxKeyTyped(typedChar, keyCode);
            tfPlantRadius.textboxKeyTyped(typedChar, keyCode);
            tfPlantMaxCount.textboxKeyTyped(typedChar, keyCode);
            tfSearchBudgetPerYield.textboxKeyTyped(typedChar, keyCode);
            tfChainWatchdogTimeoutTicks.textboxKeyTyped(typedChar, keyCode);
            tfToolBreakHandoffTimeoutTicks.textboxKeyTyped(typedChar, keyCode);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /**
     * Closes the config GUI. When opened from the mod list / mod options screen
     * ({@link #returnScreen} non-null) returns there; otherwise (inventory button /
     * no-op constructor) returns to the game HUD exactly like the old
     * {@code displayGuiScreen(null)}.
     */
    private void close() {
        mc.displayGuiScreen(returnScreen);
    }

    // ── Layout helpers ────────────────────────────────────────────────────────

    /**
     * Returns the current absolute screen-Y of content row {@code index}, accounting
     * for the current scroll offset and any multi-line rows above it.
     */
    private int contentRowScreenY(int index) {
        int y = viewportTop + TOP_PAD - scrollY;
        for (int i = 0; i < index; i++) {
            y += getRowHeight(i);
        }
        return y;
    }

    /** Maximum allowed scrollY for the active tab. */
    private int maxScroll() {
        return Math.max(0, totalContentH - viewportH);
    }

    // ── Multi-line label support ─────────────────────────────────────────────────

    /** I18n key for the content row, or {@code null}. */
    private String getRowLabelKey(int index) {
        if (activeTab == TAB_CLIENT) {
            switch (index) {
                case 0:
                    return "ezminer.config.bigRadius";
                case 1:
                    return "ezminer.config.blockLimit";
                case 2:
                    return "ezminer.config.smallRadius";
                case 3:
                    return "ezminer.config.tunnelWidth";
                case 4:
                    return "ezminer.config.logBigRadius";
                case 5:
                    return "ezminer.config.logBlockLimit";
                case 6:
                    return "ezminer.config.logFuzzyEnabled";
                case 7:
                    return "ezminer.config.previewBigRadius";
                case 8:
                    return "ezminer.config.previewBlockLimit";
                case 9:
                    return "ezminer.config.usePreview";
                case 10:
                    return "ezminer.config.useChainDoneMessage";
                case 11:
                    return "ezminer.config.chainActivationMode";
                case 12:
                    return "ezminer.config.suppressIngameInfoHud";
                case 13:
                    return "ezminer.config.hudAnimationStyle";
                case 14:
                    return "ezminer.config.renderStyle";
                case 15:
                    return "ezminer.config.blockScrollOnChainKey";
                case 16:
                    return "ezminer.config.smartToolSwitchEnabled";
                case 17:
                    return "ezminer.config.smartToolSwitchActivationMode";
                case 18:
                    return "ezminer.config.smartToolSwitchDurabilityScore";
                case 19:
                    return "ezminer.config.smartToolSwitchFullInventory";
                case 20:
                    return "ezminer.config.preferredTools";
                case 21:
                    return "ezminer.config.blockSwapRadius";
                case 22:
                    return "ezminer.config.blockSwapLimit";
                default:
                    return null;
            }
        } else {
            switch (index) {
                // ── Mining (rows 0-21) ──
                case 0:
                    return "ezminer.config.bigRadius";
                case 1:
                    return "ezminer.config.blockLimit";
                case 2:
                    return "ezminer.config.smallRadius";
                case 3:
                    return "ezminer.config.tunnelWidth";
                case 4:
                    return "ezminer.config.logBigRadius";
                case 5:
                    return "ezminer.config.logBlockLimit";
                case 6:
                    return "ezminer.config.logFuzzyEnabled";
                case 7:
                    return "ezminer.config.breakPerTick";
                case 8:
                    return "ezminer.config.cachedBreakPerTick";
                case 9:
                    return "ezminer.config.searchWorkerThreads";
                case 10:
                    return "ezminer.config.addExhaustion";
                case 11:
                    return "ezminer.config.serverPreviewRadius";
                case 12:
                    return "ezminer.config.serverPreviewLimit";
                case 13:
                    return "ezminer.config.serverUsePreview";
                case 14:
                    return "ezminer.config.enableCachedChain";
                case 15:
                    return "ezminer.config.enableChainChunkLoading";
                case 16:
                    return "ezminer.config.useChunkCachedHarvest";
                case 17:
                    return "ezminer.config.crazyMode";
                case 18:
                    return "ezminer.config.stopOnUnbreakable";
                case 19:
                    return "ezminer.config.chainIdleTimeoutSeconds";
                case 20:
                    return "ezminer.config.chainIdleCountdownSeconds";
                case 21:
                    return "ezminer.config.chainCooldownTicks";
                // ── Drops (rows 22-27) ──
                case 22:
                    return "ezminer.config.dropToPlayer";
                case 23:
                    return "ezminer.config.dropImmediately";
                case 24:
                    return "ezminer.config.blacklistExpression";
                case 25:
                    return "ezminer.config.xpDropMode";
                case 26:
                    return "ezminer.config.mergeXPOrbs";
                case 27:
                    return "ezminer.config.enableDropFallbackChain";
                // ── Special modes (rows 28-37) ──
                case 28:
                    return "ezminer.config.blockSwapRadius";
                case 29:
                    return "ezminer.config.blockSwapLimit";
                case 30:
                    return "ezminer.config.enableBlockSwapMode";
                case 31:
                    return "ezminer.config.prospectProbeIntervalSeconds";
                case 32:
                    return "ezminer.config.prospectMaxScanRadiusChunks";
                case 33:
                    return "ezminer.config.plantRadius";
                case 34:
                    return "ezminer.config.plantMaxCount";
                case 35:
                    return "ezminer.config.minesweeperCooldown";
                case 36:
                    return "ezminer.config.sudokuCooldown";
                case 37:
                    return "ezminer.config.lightGameCooldown";
                // ── System (rows 38-51) ──
                case 38:
                    return "ezminer.config.searchBudgetPerYield";
                case 39:
                    return "ezminer.config.useDualFrontierBfs";
                case 40:
                    return "ezminer.config.usePrimitiveVisitedSet";
                case 41:
                    return "ezminer.config.enableChainWatchdog";
                case 42:
                    return "ezminer.config.enableMainThreadGuard";
                case 43:
                    return "ezminer.config.enableBudgetDeadline";
                case 44:
                    return "ezminer.config.enableConfigValidation";
                case 45:
                    return "ezminer.config.enableSafeReflection";
                case 46:
                    return "ezminer.config.chainWatchdogTimeoutTicks";
                case 47:
                    return "ezminer.config.toolBreakHandoff";
                case 48:
                    return "ezminer.config.toolBreakHandoffTimeoutTicks";
                case 49:
                    return "ezminer.config.suppressHodgepodgeWarnings";
                case 50:
                    return "ezminer.config.fireBreakEvent";
                case 51:
                    return "ezminer.config.notifyNeighborsOnChainBreak";
                default:
                    return null;
            }
        }
    }

    /** Converts literal {@code \n} chars stored by MC 1.7.10's .lang parser to real newlines. */
    private static String resolveNewlines(String text) {
        return text.replace("\\n", "\n");
    }

    /** Returns {@code true} when the localised label contains a {@code \n} newline. */
    private static boolean isMultiLineLabel(String key) {
        return I18n.format(key)
            .contains("\\n");
    }

    /** Value-only button text for boolean options (no label prefix). */
    private static String boolValue(boolean value) {
        return value ? "§aON§r" : "§cOFF§r";
    }

    /**
     * Wraps the localised label into visual lines that fit {@link #LABEL_MAX_WIDTH}
     * using vanilla {@code FontRenderer.listFormattedStringToWidth} (the chat
     * wrapper — breaks on spaces, per-character for CJK), so long Chinese labels
     * stay fully readable instead of being clipped. The method already expands
     * {@code \n} into line breaks.
     */
    @SuppressWarnings("unchecked")
    private List<String> splitLabel(String text) {
        return (List<String>) mc.fontRenderer.listFormattedStringToWidth(text, LABEL_MAX_WIDTH);
    }

    /**
     * Returns the number of visual lines the localised label occupies when wrapped
     * at {@link #LABEL_MAX_WIDTH}. Must match {@link #splitLabel} so row heights,
     * control centering and the rendered text always agree.
     */
    private int getLabelRenderLines(String key) {
        if (key == null) return 1;
        int total = splitLabel(resolveNewlines(I18n.format(key))).size();
        return Math.max(1, total);
    }

    /**
     * Returns {@code true} when {@code index} is the last content row before a
     * section change. An extra {@link #SECTION_GAP} is appended to these rows so
     * the next section's header can be drawn without overlapping any content.
     */
    private boolean isSectionBreak(int index) {
        if (activeTab == TAB_CLIENT) {
            return index == 3 || index == 6 || index == 8 || index == 15 || index == 20; // after Mining, Tree Felling,
                                                                                         // Preview, Options, Smart
                                                                                         // Tool Switch
        }
        return index == 3 || index == 6 || index == 21 || index == 27 || index == 37 || index == 51; // after Mining
                                                                                                     // sub-groups,
                                                                                                     // Mining, Drops,
                                                                                                     // Special Modes,
                                                                                                     // System
    }

    /** Content height of a row excluding any section gap. */
    private int getContentRowHeight(int index) {
        String key = getRowLabelKey(index);
        int lines = getLabelRenderLines(key);
        return ROW_H + (lines - 1) * (mc.fontRenderer.FONT_HEIGHT + EXTRA_LINE_SPACING);
    }

    /** Total height including any {@link #SECTION_GAP} after section breaks. */
    private int getRowHeight(int index) {
        int h = getContentRowHeight(index);
        if (isSectionBreak(index)) {
            h += SECTION_GAP;
        }
        return h;
    }

    /** First line of text before any {@code \n}, or the whole string. */
    private static String firstLine(String text) {
        String converted = resolveNewlines(text);
        int idx = converted.indexOf('\n');
        return idx >= 0 ? converted.substring(0, idx) : converted;
    }

    /** Recalculates totalContentH based on active tab row count and multi-line labels. */
    private void recalcTotalContentH() {
        int rows = (activeTab == TAB_CLIENT) ? MAX_CONTENT_ROWS : SERVER_CONTENT_ROWS;
        int total = TOP_PAD;
        for (int i = 0; i < rows; i++) {
            total += getRowHeight(i);
        }
        totalContentH = total;
    }

    /** Vertically-centered Y for a control on the given row (gap excluded). */
    private int getControlY(int index) {
        int rowTop = contentRowScreenY(index);
        int contentH = getContentRowHeight(index);
        if (contentH <= ROW_H) return rowTop;
        return rowTop + (contentH - FIELD_H) / 2;
    }

    /** Re-positions all scrollable controls after scroll/tab change. */
    private void updateScrolledPositions() {
        // Clamp first
        scrollY = MathHelper.clamp_int(scrollY, 0, maxScroll());

        if (activeTab == TAB_CLIENT) {
            tfClientBigRadius.yPosition = getControlY(0);
            tfClientBlockLimit.yPosition = getControlY(1);
            tfClientSmallRadius.yPosition = getControlY(2);
            tfClientTunnelWidth.yPosition = getControlY(3);
            tfClientLogBigRadius.yPosition = getControlY(4);
            tfClientLogBlockLimit.yPosition = getControlY(5);
            setScrolledButtonY(BTN_LOG_FUZZY_ENABLED, getControlY(6));
            tfPreviewBigRadius.yPosition = getControlY(7);
            tfPreviewBlockLimit.yPosition = getControlY(8);

            setScrolledButtonY(BTN_USE_PREVIEW, getControlY(9));
            setScrolledButtonY(BTN_USE_CHAIN_DONE_MSG, getControlY(10));
            setScrolledButtonY(BTN_CHAIN_ACTIVATION_MODE, getControlY(11));
            setScrolledButtonY(BTN_SUPPRESS_INGAME_INFO, getControlY(12));
            setScrolledButtonY(BTN_HUD_ANIM_STYLE, getControlY(13));
            setScrolledButtonY(BTN_RENDER_STYLE, getControlY(14));
            setScrolledButtonY(BTN_BLOCK_SCROLL_ON_CHAIN_KEY, getControlY(15));
            setScrolledButtonY(BTN_SMART_TOOL_SWITCH_ENABLED, getControlY(16));
            setScrolledButtonY(BTN_SMART_TOOL_SWITCH_ACTIVATION_MODE, getControlY(17));
            setScrolledButtonY(BTN_SMART_TOOL_SWITCH_DURABILITY_SCORE, getControlY(18));
            setScrolledButtonY(BTN_SMART_TOOL_SWITCH_FULL_INVENTORY, getControlY(19));
            tfPreferredTools.yPosition = getControlY(20);

            tfClientBlockSwapRadius.yPosition = getControlY(21);
            tfClientBlockSwapLimit.yPosition = getControlY(22);

            // Keep each sync button glued to its text field's row.
            for (ClientCapSyncTarget target : ClientCapSyncTarget.values()) {
                setScrolledButtonY(BTN_CLIENT_SYNC_BASE + target.ordinal(), getControlY(target.row()));
            }
        } else if (EZMiner.clientIsOp) {
            // Mining (rows 0-21)
            tfServerBigRadius.yPosition = getControlY(0);
            tfServerBlockLimit.yPosition = getControlY(1);
            tfServerSmallRadius.yPosition = getControlY(2);
            tfServerTunnelWidth.yPosition = getControlY(3);
            tfServerLogBigRadius.yPosition = getControlY(4);
            tfServerLogBlockLimit.yPosition = getControlY(5);
            setScrolledButtonY(BTN_SERVER_LOG_FUZZY_ENABLED, getControlY(6));
            tfBreakPerTick.yPosition = getControlY(7);
            tfCachedBreakPerTick.yPosition = getControlY(8);
            tfSearchWorkerThreads.yPosition = getControlY(9);
            tfAddExhaustion.yPosition = getControlY(10);
            tfServerMaxPreviewRadius.yPosition = getControlY(11);
            tfServerMaxPreviewLimit.yPosition = getControlY(12);
            setScrolledButtonY(BTN_SERVER_USE_PREVIEW, getControlY(13));
            setScrolledButtonY(BTN_SERVER_ENABLE_CACHED_CHAIN, getControlY(14));
            setScrolledButtonY(BTN_SERVER_ENABLE_CHAIN_CHUNK_LOADING, getControlY(15));
            setScrolledButtonY(BTN_SERVER_USE_CHUNK_CACHED_HARVEST, getControlY(16));
            setScrolledButtonY(BTN_SERVER_CRAZY_MODE, getControlY(17));
            setScrolledButtonY(BTN_SERVER_STOP_ON_UNBREAKABLE, getControlY(18));
            tfChainIdleTimeout.yPosition = getControlY(19);
            tfChainIdleCountdown.yPosition = getControlY(20);
            tfChainCooldownTicks.yPosition = getControlY(21);

            // Drops (rows 22-27)
            setScrolledButtonY(BTN_SERVER_DROP_TO_PLAYER, getControlY(22));
            setScrolledButtonY(BTN_SERVER_DROP_IMMEDIATELY, getControlY(23));
            tfServerBlacklist.yPosition = getControlY(24);
            setScrolledButtonY(BTN_SERVER_XP_DROP_MODE, getControlY(25));
            setScrolledButtonY(BTN_SERVER_MERGE_XP_ORBS, getControlY(26));
            setScrolledButtonY(BTN_SERVER_ENABLE_DROP_FALLBACK_CHAIN, getControlY(27));

            // Special modes (rows 28-37)
            tfServerBlockSwapRadius.yPosition = getControlY(28);
            tfServerBlockSwapLimit.yPosition = getControlY(29);
            setScrolledButtonY(BTN_SERVER_ENABLE_BLOCK_SWAP, getControlY(30));
            tfProspectProbeInterval.yPosition = getControlY(31);
            tfProspectMaxScanRadius.yPosition = getControlY(32);
            tfPlantRadius.yPosition = getControlY(33);
            tfPlantMaxCount.yPosition = getControlY(34);
            tfMinesweeperCooldown.yPosition = getControlY(35);
            tfSudokuCooldown.yPosition = getControlY(36);
            tfLightGameCooldown.yPosition = getControlY(37);

            // System (rows 38-51)
            tfSearchBudgetPerYield.yPosition = getControlY(38);
            setScrolledButtonY(BTN_SERVER_USE_DUAL_FRONTIER_BFS, getControlY(39));
            setScrolledButtonY(BTN_SERVER_USE_PRIMITIVE_VISITED_SET, getControlY(40));
            setScrolledButtonY(BTN_SERVER_ENABLE_CHAIN_WATCHDOG, getControlY(41));
            setScrolledButtonY(BTN_SERVER_ENABLE_MAIN_THREAD_GUARD, getControlY(42));
            setScrolledButtonY(BTN_SERVER_ENABLE_BUDGET_DEADLINE, getControlY(43));
            setScrolledButtonY(BTN_SERVER_ENABLE_CONFIG_VALIDATION, getControlY(44));
            setScrolledButtonY(BTN_SERVER_ENABLE_SAFE_REFLECTION, getControlY(45));
            tfChainWatchdogTimeoutTicks.yPosition = getControlY(46);
            setScrolledButtonY(BTN_SERVER_ENABLE_TOOL_BREAK_HANDOFF, getControlY(47));
            tfToolBreakHandoffTimeoutTicks.yPosition = getControlY(48);
            setScrolledButtonY(BTN_SERVER_SUPPRESS_HODGEPODGE_WARNINGS, getControlY(49));
            setScrolledButtonY(BTN_SERVER_FIRE_BREAK_EVENT, getControlY(50));
            setScrolledButtonY(BTN_SERVER_NOTIFY_NEIGHBORS, getControlY(51));
        }

        // Update per-button visibility: hide when scrolled out of viewport.
        updateTabVisibility();
    }

    @SuppressWarnings("unchecked")
    private void setScrolledButtonY(int id, int y) {
        for (Object obj : buttonList) {
            GuiButton btn = (GuiButton) obj;
            if (btn.id == id) {
                btn.yPosition = y;
                return;
            }
        }
    }

    // ── Field initialisation ──────────────────────────────────────────────────

    private void initClientFields() {
        int fx = guiLeft + FIELD_X;
        tfClientBigRadius = field(fx, contentRowScreenY(0), String.valueOf(Config.clientBigRadius));
        tfClientBlockLimit = field(fx, contentRowScreenY(1), String.valueOf(Config.clientBlockLimit));
        tfClientSmallRadius = field(fx, contentRowScreenY(2), String.valueOf(Config.clientSmallRadius));
        tfClientTunnelWidth = field(fx, contentRowScreenY(3), String.valueOf(Config.clientTunnelWidth));
        tfClientLogBigRadius = field(fx, contentRowScreenY(4), String.valueOf(Config.clientLogBigRadius));
        tfClientLogBlockLimit = field(fx, contentRowScreenY(5), String.valueOf(Config.clientLogBlockLimit));
        tfPreviewBigRadius = field(fx, contentRowScreenY(7), String.valueOf(Config.previewBigRadius));
        tfPreviewBlockLimit = field(fx, contentRowScreenY(8), String.valueOf(Config.previewBlockLimit));
        tfClientBlockSwapRadius = field(fx, contentRowScreenY(21), String.valueOf(Config.clientBlockSwapRadius));
        tfClientBlockSwapLimit = field(fx, contentRowScreenY(22), String.valueOf(Config.clientBlockSwapLimit));
        tfPreferredTools = field(fx, contentRowScreenY(20), Config.preferredTools);
    }

    private void initServerFields() {
        int fx = guiLeft + FIELD_X;
        // Use runtime-synced server values for display, not the client's local Config.* fields.
        // In multiplayer the client's Config.bigRadius/blockLimit/etc. are loaded from the client's
        // local copy of the server config file and are NEVER updated after a GUI save — the server
        // writes to ITS file and syncs these limits back via PacketServerConfig, which stores them
        // in runtimeServerMax* fields. Reading from runtimeServerMax* ensures the GUI always shows
        // the actual server-side value.
        tfServerBigRadius = field(
            fx,
            contentRowScreenY(0),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxBigRadius, Config.bigRadius)));
        tfServerBlockLimit = field(
            fx,
            contentRowScreenY(1),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxBlockLimit, Config.blockLimit)));
        tfServerSmallRadius = field(
            fx,
            contentRowScreenY(2),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxSmallRadius, Config.smallRadius)));
        tfServerTunnelWidth = field(
            fx,
            contentRowScreenY(3),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxTunnelWidth, Config.tunnelWidth)));
        tfServerLogBigRadius = field(
            fx,
            contentRowScreenY(4),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxLogBigRadius, Config.logBigRadius)));
        tfServerLogBlockLimit = field(
            fx,
            contentRowScreenY(5),
            String.valueOf(serverValueForDisplay(Config.runtimeServerMaxLogBlockLimit, Config.logBlockLimit)));
        tfBreakPerTick = field(fx, contentRowScreenY(7), String.valueOf(Config.breakPerTick));
        tfCachedBreakPerTick = field(fx, contentRowScreenY(8), String.valueOf(Config.cachedBreakPerTick));
        tfSearchWorkerThreads = field(fx, contentRowScreenY(9), String.valueOf(Config.searchWorkerThreads));
        tfAddExhaustion = field(fx, contentRowScreenY(10), String.valueOf(Config.addExhaustion));
        tfServerMaxPreviewRadius = field(fx, contentRowScreenY(11), String.valueOf(Config.serverMaxPreviewBigRadius));
        tfServerMaxPreviewLimit = field(fx, contentRowScreenY(12), String.valueOf(Config.serverMaxPreviewBlockLimit));
        tfChainIdleTimeout = field(fx, contentRowScreenY(19), String.valueOf(Config.chainIdleTimeoutSeconds));
        tfChainIdleCountdown = field(fx, contentRowScreenY(20), String.valueOf(Config.chainIdleCountdownSeconds));
        tfChainCooldownTicks = field(fx, contentRowScreenY(21), String.valueOf(Config.chainCooldownTicks));
        tfServerBlacklist = field(fx, contentRowScreenY(24), Config.blacklistExpression);
        tfServerBlacklist.setMaxStringLength(512);
        tfServerBlockSwapRadius = field(fx, contentRowScreenY(28), String.valueOf(Config.blockSwapRadius));
        tfServerBlockSwapLimit = field(fx, contentRowScreenY(29), String.valueOf(Config.blockSwapLimit));
        tfProspectProbeInterval = field(fx, contentRowScreenY(31), String.valueOf(Config.prospectProbeIntervalSeconds));
        tfProspectMaxScanRadius = field(fx, contentRowScreenY(32), String.valueOf(Config.prospectMaxScanRadiusChunks));
        tfPlantRadius = field(fx, contentRowScreenY(33), String.valueOf(Config.plantRadius));
        tfPlantMaxCount = field(fx, contentRowScreenY(34), String.valueOf(Config.plantMaxCount));
        tfMinesweeperCooldown = field(
            fx,
            contentRowScreenY(35),
            String.valueOf(Config.minesweeperProbeCooldownSeconds));
        tfSudokuCooldown = field(fx, contentRowScreenY(36), String.valueOf(Config.sudokuProbeCooldownSeconds));
        tfLightGameCooldown = field(fx, contentRowScreenY(37), String.valueOf(Config.lightGameCooldownSeconds));
        tfSearchBudgetPerYield = field(fx, contentRowScreenY(38), String.valueOf(Config.searchBudgetPerYield));
        tfChainWatchdogTimeoutTicks = field(
            fx,
            contentRowScreenY(46),
            String.valueOf(Config.chainWatchdogTimeoutTicks));
        tfToolBreakHandoffTimeoutTicks = field(
            fx,
            contentRowScreenY(48),
            String.valueOf(Config.toolBreakHandoffTimeoutTicks));
    }

    private GuiTextField field(int x, int y, String initialText) {
        GuiTextField tf = new GuiTextField(mc.fontRenderer, x, y, FIELD_W, FIELD_H);
        tf.setText(initialText);
        return tf;
    }

    // ── Input validation ──────────────────────────────────────────────────────

    /**
     * Registers the validation rule of every config input field. Bounds mirror the
     * values the Apply path really enforces ({@code Config} load clamps plus the ranges
     * {@code PacketSaveServerConfig} accepts), so "valid" means "applied as typed".
     * Client-tab numbers carry the server cap they are silently clamped to — that is
     * the only case reported as {@link FieldValidationStatus#EXCEEDS_SERVER_CAP}.
     */
    private void initFieldRules() {
        fieldRules.clear();

        // ── Client tab: hard range where Config clamps it, plus the server cap the
        // value is silently clamped to on apply / sync ──────────────────────────
        bind(TAB_CLIENT, tfClientBigRadius, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.BIG_RADIUS));
        bind(TAB_CLIENT, tfClientBlockLimit, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.BLOCK_LIMIT));
        bind(TAB_CLIENT, tfClientSmallRadius, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.SMALL_RADIUS));
        bind(TAB_CLIENT, tfClientTunnelWidth, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.TUNNEL_WIDTH));
        bind(TAB_CLIENT, tfClientLogBigRadius, cappedInteger(8, 64, ClientCapSyncTarget.LOG_BIG_RADIUS));
        bind(TAB_CLIENT, tfClientLogBlockLimit, cappedInteger(8, NO_LIMIT, ClientCapSyncTarget.LOG_BLOCK_LIMIT));
        bind(TAB_CLIENT, tfPreviewBigRadius, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.PREVIEW_BIG_RADIUS));
        bind(TAB_CLIENT, tfPreviewBlockLimit, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.PREVIEW_BLOCK_LIMIT));
        bind(TAB_CLIENT, tfClientBlockSwapRadius, cappedInteger(0, 32, ClientCapSyncTarget.BLOCK_SWAP_RADIUS));
        bind(TAB_CLIENT, tfClientBlockSwapLimit, cappedInteger(0, NO_LIMIT, ClientCapSyncTarget.BLOCK_SWAP_LIMIT));
        bind(TAB_CLIENT, tfPreferredTools, ConfigFieldRule.registryList());

        // ── Server tab: no server cap, only the ranges the server enforces ──────
        bind(TAB_SERVER, tfServerBigRadius, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerBlockLimit, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerSmallRadius, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerTunnelWidth, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerLogBigRadius, ConfigFieldRule.integer(8, 64));
        bind(TAB_SERVER, tfServerLogBlockLimit, ConfigFieldRule.integer(8, NO_LIMIT));
        bind(TAB_SERVER, tfBreakPerTick, ConfigFieldRule.integer(1, 512));
        bind(TAB_SERVER, tfCachedBreakPerTick, ConfigFieldRule.integer(1, 1024));
        bind(TAB_SERVER, tfSearchWorkerThreads, ConfigFieldRule.integer(0, 8));
        bind(TAB_SERVER, tfAddExhaustion, ConfigFieldRule.decimal(-1000.0, 1000.0));
        bind(TAB_SERVER, tfServerMaxPreviewRadius, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerMaxPreviewLimit, ConfigFieldRule.integer(0, NO_LIMIT));
        // -1 disables the idle timeout / countdown; 0 means the same and stays valid.
        bind(TAB_SERVER, tfChainIdleTimeout, ConfigFieldRule.integer(-1, NO_LIMIT));
        bind(TAB_SERVER, tfChainIdleCountdown, ConfigFieldRule.integer(-1, NO_LIMIT));
        bind(TAB_SERVER, tfChainCooldownTicks, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfServerBlacklist, ConfigFieldRule.itemExpression());
        bind(TAB_SERVER, tfServerBlockSwapRadius, ConfigFieldRule.integer(0, 32));
        bind(TAB_SERVER, tfServerBlockSwapLimit, ConfigFieldRule.integer(0, NO_LIMIT));
        bind(TAB_SERVER, tfSearchBudgetPerYield, ConfigFieldRule.integer(0, 4096));
        bind(TAB_SERVER, tfChainWatchdogTimeoutTicks, ConfigFieldRule.integer(20, 1200));
        bind(TAB_SERVER, tfToolBreakHandoffTimeoutTicks, ConfigFieldRule.integer(1, 40));
        bind(TAB_SERVER, tfProspectProbeInterval, ConfigFieldRule.decimal(0.1, 3600.0));
        bind(TAB_SERVER, tfProspectMaxScanRadius, ConfigFieldRule.integer(1, 7));
        bind(TAB_SERVER, tfPlantRadius, ConfigFieldRule.integer(1, 12));
        bind(TAB_SERVER, tfPlantMaxCount, ConfigFieldRule.integer(1, 256));
        bind(TAB_SERVER, tfMinesweeperCooldown, ConfigFieldRule.decimal(0.0, 3600.0));
        bind(TAB_SERVER, tfSudokuCooldown, ConfigFieldRule.decimal(0.0, 3600.0));
        bind(TAB_SERVER, tfLightGameCooldown, ConfigFieldRule.decimal(0.0, 3600.0));
    }

    /** Binds a rule to a field; fields of a hidden tab (non-OP server tab) are skipped. */
    private void bind(int tab, GuiTextField field, ConfigFieldRule rule) {
        if (field != null) fieldRules.add(new FieldRuleBinding(tab, field, rule));
    }

    /** {@link ConfigFieldRule#cappedInteger} with the cap read from a sync target. */
    private static ConfigFieldRule cappedInteger(int min, int max, ClientCapSyncTarget target) {
        IntSupplier cap = target::serverMax;
        return ConfigFieldRule.cappedInteger(min, max, cap);
    }

    /** The binding whose field sits under the cursor on the active tab, or {@code null}. */
    private FieldRuleBinding hoveredFieldRule(int mouseX, int mouseY) {
        for (int i = 0; i < fieldRules.size(); i++) {
            FieldRuleBinding binding = fieldRules.get(i);
            if (binding.tab != activeTab) continue;
            GuiTextField field = binding.field;
            // Scrolled-out fields keep a yPosition off the viewport; skip them so a
            // stale position can never produce a tooltip.
            if (!isInViewport(field.yPosition)) continue;
            if (mouseX >= field.xPosition && mouseX < field.xPosition + field.width
                && mouseY >= field.yPosition
                && mouseY < field.yPosition + field.height) {
                return binding;
            }
        }
        return null;
    }

    /** Red outline around every invalid input on the active tab, clipped to the viewport. */
    private void drawInvalidFieldOutlines() {
        for (int i = 0; i < fieldRules.size(); i++) {
            FieldRuleBinding binding = fieldRules.get(i);
            if (binding.tab != activeTab) continue;
            GuiTextField field = binding.field;
            if (!isInViewport(field.yPosition)) continue;
            if (binding.rule.status(field.getText())
                .isValid()) continue;
            drawFieldOutline(field.xPosition, field.yPosition, field.width, field.height, INVALID_OUTLINE_COLOR);
        }
    }

    /** 1px rectangle just outside the given field rectangle. */
    private void drawFieldOutline(int x, int y, int w, int h, int color) {
        drawRect(x - 1, y - 1, x + w + 1, y, color);
        drawRect(x - 1, y + h, x + w + 1, y + h + 1, color);
        drawRect(x - 1, y, x, y + h, color);
        drawRect(x + w, y, x + w + 1, y + h, color);
    }

    /** One config text field together with the rule used to validate its contents. */
    private static final class FieldRuleBinding {

        /** Tab the field belongs to: {@link #TAB_CLIENT} or {@link #TAB_SERVER}. */
        private final int tab;
        private final GuiTextField field;
        private final ConfigFieldRule rule;

        private FieldRuleBinding(int tab, GuiTextField field, ConfigFieldRule rule) {
            this.tab = tab;
            this.field = field;
            this.rule = rule;
        }
    }

    /**
     * Creates an option-toggle button. If the label is multi-line ({@code \n}) the
     * button is rendered compact at the right edge so the full label text can sit
     * beside it without overlapping; otherwise it fills the entire row as both label
     * and control.
     *
     * @param id          button ID
     * @param row         content row index
     * @param labelKey    I18n key used to check for {@code \n}
     * @param fullText    display string for the full-width (single-line) variant
     * @param compactText display string for the compact (multi-line) variant
     */
    private GuiButton newOptionButton(int id, int row, String labelKey, String fullText, String compactText) {
        if (isMultiLineLabel(labelKey)) {
            return new GuiButton(id, guiLeft + FIELD_X, contentRowScreenY(row), FIELD_W, FIELD_H, compactText);
        }
        int bx = guiLeft + LABEL_X;
        int bw = GUI_W - 2 * LABEL_X - SCROLLBAR_W - 2;
        return new GuiButton(id, bx, contentRowScreenY(row), bw, FIELD_H, fullText);
    }

    // ── Draw helpers ──────────────────────────────────────────────────────────

    private void drawClientTab() {
        int lx = guiLeft + LABEL_X;
        int lc = 0xCCCCCC;

        // Mining section — header drawn inside the TOP_PAD area above row 0
        drawSectionHeader(lx, contentRowScreenY(0) - 10, "ezminer.gui.section.mining");
        drawRow(lx, contentRowScreenY(0), lc, "ezminer.config.bigRadius", tfClientBigRadius);
        drawRow(lx, contentRowScreenY(1), lc, "ezminer.config.blockLimit", tfClientBlockLimit);
        drawRow(lx, contentRowScreenY(2), lc, "ezminer.config.smallRadius", tfClientSmallRadius);
        drawRow(lx, contentRowScreenY(3), lc, "ezminer.config.tunnelWidth", tfClientTunnelWidth);

        // Tree Felling section — header inside the SECTION_GAP appended below row 3
        drawSectionHeader(lx, contentRowScreenY(3) + getContentRowHeight(3) + 4, "ezminer.gui.section.treeFelling");
        drawRow(lx, contentRowScreenY(4), lc, "ezminer.config.logBigRadius", tfClientLogBigRadius);
        drawRow(lx, contentRowScreenY(5), lc, "ezminer.config.logBlockLimit", tfClientLogBlockLimit);
        drawButtonRowLabel(lx, contentRowScreenY(6), lc, "ezminer.config.logFuzzyEnabled");

        // Preview section — header inside the SECTION_GAP appended below row 6
        drawSectionHeader(lx, contentRowScreenY(6) + getContentRowHeight(6) + 4, "ezminer.gui.section.preview");
        drawRow(lx, contentRowScreenY(7), lc, "ezminer.config.previewBigRadius", tfPreviewBigRadius);
        drawRow(lx, contentRowScreenY(8), lc, "ezminer.config.previewBlockLimit", tfPreviewBlockLimit);

        // Options section — header inside the SECTION_GAP appended below row 8.
        drawSectionHeader(lx, contentRowScreenY(8) + getContentRowHeight(8) + 4, "ezminer.gui.section.options");
        drawButtonRowLabel(lx, contentRowScreenY(9), lc, "ezminer.config.usePreview");
        drawButtonRowLabel(lx, contentRowScreenY(10), lc, "ezminer.config.useChainDoneMessage");
        drawButtonRowLabel(lx, contentRowScreenY(11), lc, "ezminer.config.chainActivationMode");
        drawButtonRowLabel(lx, contentRowScreenY(12), lc, "ezminer.config.suppressIngameInfoHud");
        drawButtonRowLabel(lx, contentRowScreenY(13), lc, "ezminer.config.hudAnimationStyle");
        drawButtonRowLabel(lx, contentRowScreenY(14), lc, "ezminer.config.renderStyle");
        drawButtonRowLabel(lx, contentRowScreenY(15), lc, "ezminer.config.blockScrollOnChainKey");
        // Smart Tool Switch section
        drawSectionHeader(
            lx,
            contentRowScreenY(15) + getContentRowHeight(15) + 4,
            "ezminer.gui.section.smartToolSwitch");
        drawButtonRowLabel(lx, contentRowScreenY(16), lc, "ezminer.config.smartToolSwitchEnabled");
        drawButtonRowLabel(lx, contentRowScreenY(17), lc, "ezminer.config.smartToolSwitchActivationMode");
        drawButtonRowLabel(lx, contentRowScreenY(18), lc, "ezminer.config.smartToolSwitchDurabilityScore");
        drawButtonRowLabel(lx, contentRowScreenY(19), lc, "ezminer.config.smartToolSwitchFullInventory");
        drawRow(lx, contentRowScreenY(20), lc, "ezminer.config.preferredTools", tfPreferredTools);

        // Block Swap section — header inside gap after row 20 (Smart Tool Switch section end)
        drawSectionHeader(lx, contentRowScreenY(20) + getContentRowHeight(20) + 4, "ezminer.gui.section.blockSwap");
        drawRow(lx, contentRowScreenY(21), lc, "ezminer.config.blockSwapRadius", tfClientBlockSwapRadius);
        drawRow(lx, contentRowScreenY(22), lc, "ezminer.config.blockSwapLimit", tfClientBlockSwapLimit);
    }

    private void drawServerTab() {
        int lx = guiLeft + LABEL_X;
        int lc = 0xCCCCCC;

        // ── Mining section (rows 0-21) — header drawn inside the TOP_PAD area above row 0
        drawSectionHeader(lx, contentRowScreenY(0) - 10, "ezminer.gui.section.mining");
        drawRow(lx, contentRowScreenY(0), lc, "ezminer.config.bigRadius", tfServerBigRadius);
        drawRow(lx, contentRowScreenY(1), lc, "ezminer.config.blockLimit", tfServerBlockLimit);
        drawRow(lx, contentRowScreenY(2), lc, "ezminer.config.smallRadius", tfServerSmallRadius);
        drawRow(lx, contentRowScreenY(3), lc, "ezminer.config.tunnelWidth", tfServerTunnelWidth);

        // Tree felling sub-group (gap after row 3, no header)
        drawRow(lx, contentRowScreenY(4), lc, "ezminer.config.logBigRadius", tfServerLogBigRadius);
        drawRow(lx, contentRowScreenY(5), lc, "ezminer.config.logBlockLimit", tfServerLogBlockLimit);
        drawButtonRowLabel(lx, contentRowScreenY(6), lc, "ezminer.config.logFuzzyEnabled");

        // Mining extended sub-group (gap after row 6, no header)
        drawRow(lx, contentRowScreenY(7), lc, "ezminer.config.breakPerTick", tfBreakPerTick);
        drawRow(lx, contentRowScreenY(8), lc, "ezminer.config.cachedBreakPerTick", tfCachedBreakPerTick);
        drawRow(lx, contentRowScreenY(9), lc, "ezminer.config.searchWorkerThreads", tfSearchWorkerThreads);
        drawRow(lx, contentRowScreenY(10), lc, "ezminer.config.addExhaustion", tfAddExhaustion);
        drawRow(lx, contentRowScreenY(11), lc, "ezminer.config.serverPreviewRadius", tfServerMaxPreviewRadius);
        drawRow(lx, contentRowScreenY(12), lc, "ezminer.config.serverPreviewLimit", tfServerMaxPreviewLimit);
        drawButtonRowLabel(lx, contentRowScreenY(13), lc, "ezminer.config.serverUsePreview");
        drawButtonRowLabel(lx, contentRowScreenY(14), lc, "ezminer.config.enableCachedChain");
        drawButtonRowLabel(lx, contentRowScreenY(15), lc, "ezminer.config.enableChainChunkLoading");
        drawButtonRowLabel(lx, contentRowScreenY(16), lc, "ezminer.config.useChunkCachedHarvest");
        drawButtonRowLabel(lx, contentRowScreenY(17), lc, "ezminer.config.crazyMode");
        drawButtonRowLabel(lx, contentRowScreenY(18), lc, "ezminer.config.stopOnUnbreakable");
        drawRow(lx, contentRowScreenY(19), lc, "ezminer.config.chainIdleTimeoutSeconds", tfChainIdleTimeout);
        drawRow(lx, contentRowScreenY(20), lc, "ezminer.config.chainIdleCountdownSeconds", tfChainIdleCountdown);
        drawRow(lx, contentRowScreenY(21), lc, "ezminer.config.chainCooldownTicks", tfChainCooldownTicks);

        // ── Drops section (rows 22-27) — header inside the SECTION_GAP below row 21;
        // getContentRowHeight accounts for row 21's label height (per GUI layout convention).
        drawSectionHeader(lx, contentRowScreenY(21) + getContentRowHeight(21) + 4, "ezminer.gui.section.drops");
        drawButtonRowLabel(lx, contentRowScreenY(22), lc, "ezminer.config.dropToPlayer");
        drawButtonRowLabel(lx, contentRowScreenY(23), lc, "ezminer.config.dropImmediately");
        drawRow(lx, contentRowScreenY(24), lc, "ezminer.config.blacklistExpression", tfServerBlacklist);
        drawButtonRowLabel(lx, contentRowScreenY(25), lc, "ezminer.config.xpDropMode");
        drawButtonRowLabel(lx, contentRowScreenY(26), lc, "ezminer.config.mergeXPOrbs");
        drawButtonRowLabel(lx, contentRowScreenY(27), lc, "ezminer.config.enableDropFallbackChain");

        // ── Special Modes section (rows 28-37) — header inside the SECTION_GAP below row 27
        drawSectionHeader(lx, contentRowScreenY(27) + getContentRowHeight(27) + 4, "ezminer.gui.section.modes");
        drawRow(lx, contentRowScreenY(28), lc, "ezminer.config.blockSwapRadius", tfServerBlockSwapRadius);
        drawRow(lx, contentRowScreenY(29), lc, "ezminer.config.blockSwapLimit", tfServerBlockSwapLimit);
        drawButtonRowLabel(lx, contentRowScreenY(30), lc, "ezminer.config.enableBlockSwapMode");
        drawRow(lx, contentRowScreenY(31), lc, "ezminer.config.prospectProbeIntervalSeconds", tfProspectProbeInterval);
        drawRow(lx, contentRowScreenY(32), lc, "ezminer.config.prospectMaxScanRadiusChunks", tfProspectMaxScanRadius);
        drawRow(lx, contentRowScreenY(33), lc, "ezminer.config.plantRadius", tfPlantRadius);
        drawRow(lx, contentRowScreenY(34), lc, "ezminer.config.plantMaxCount", tfPlantMaxCount);
        drawRow(lx, contentRowScreenY(35), lc, "ezminer.config.minesweeperCooldown", tfMinesweeperCooldown);
        drawRow(lx, contentRowScreenY(36), lc, "ezminer.config.sudokuCooldown", tfSudokuCooldown);
        drawRow(lx, contentRowScreenY(37), lc, "ezminer.config.lightGameCooldown", tfLightGameCooldown);

        // ── System section (rows 38-51) — header inside the SECTION_GAP below row 37
        drawSectionHeader(lx, contentRowScreenY(37) + getContentRowHeight(37) + 4, "ezminer.gui.section.system");
        drawRow(lx, contentRowScreenY(38), lc, "ezminer.config.searchBudgetPerYield", tfSearchBudgetPerYield);
        drawButtonRowLabel(lx, contentRowScreenY(39), lc, "ezminer.config.useDualFrontierBfs");
        drawButtonRowLabel(lx, contentRowScreenY(40), lc, "ezminer.config.usePrimitiveVisitedSet");
        drawButtonRowLabel(lx, contentRowScreenY(41), lc, "ezminer.config.enableChainWatchdog");
        drawButtonRowLabel(lx, contentRowScreenY(42), lc, "ezminer.config.enableMainThreadGuard");
        drawButtonRowLabel(lx, contentRowScreenY(43), lc, "ezminer.config.enableBudgetDeadline");
        drawButtonRowLabel(lx, contentRowScreenY(44), lc, "ezminer.config.enableConfigValidation");
        drawButtonRowLabel(lx, contentRowScreenY(45), lc, "ezminer.config.enableSafeReflection");
        drawRow(lx, contentRowScreenY(46), lc, "ezminer.config.chainWatchdogTimeoutTicks", tfChainWatchdogTimeoutTicks);
        drawButtonRowLabel(lx, contentRowScreenY(47), lc, "ezminer.config.toolBreakHandoff");
        drawRow(
            lx,
            contentRowScreenY(48),
            lc,
            "ezminer.config.toolBreakHandoffTimeoutTicks",
            tfToolBreakHandoffTimeoutTicks);
        drawButtonRowLabel(lx, contentRowScreenY(49), lc, "ezminer.config.suppressHodgepodgeWarnings");
        drawButtonRowLabel(lx, contentRowScreenY(50), lc, "ezminer.config.fireBreakEvent");
        drawButtonRowLabel(lx, contentRowScreenY(51), lc, "ezminer.config.notifyNeighborsOnChainBreak");
    }

    private void drawRow(int labelX, int y, int color, String labelKey, GuiTextField field) {
        List<String> lines = splitLabel(resolveNewlines(I18n.format(labelKey)));
        int fontH = mc.fontRenderer.FONT_HEIGHT;
        for (int i = 0; i < lines.size(); i++) {
            String line = (i == 0 && lines.size() == 1) ? lines.get(0) + ":" : lines.get(i);
            mc.fontRenderer.drawStringWithShadow(line, labelX, y + 2 + i * (fontH + EXTRA_LINE_SPACING), color);
        }
        field.drawTextBox();
    }

    /**
     * Draws a multi-line label for a button row. For single-line labels this is a
     * no-op — the button's own displayString already shows the text. For multi-line
     * labels (containing {@code \n}), each line is wrapped at
     * {@link #LABEL_MAX_WIDTH} so it never overlaps the compact right-hand button.
     */
    private void drawButtonRowLabel(int labelX, int rowY, int color, String labelKey) {
        String text = resolveNewlines(I18n.format(labelKey));
        if (!text.contains("\n")) return; // single-line: button text is sufficient
        List<String> lines = splitLabel(text);
        int fontH = mc.fontRenderer.FONT_HEIGHT;
        for (int i = 0; i < lines.size(); i++) {
            mc.fontRenderer
                .drawStringWithShadow(lines.get(i), labelX, rowY + 2 + i * (fontH + EXTRA_LINE_SPACING), color);
        }
    }

    private void drawSectionHeader(int x, int y, String labelKey) {
        String text = "§9§l— §7" + I18n.format(labelKey) + " §9§l—";
        // Subtle spacer strip above the header for visual separation
        int spacerY = y - 1;
        drawRect(x, spacerY, x + GUI_W - 2 * LABEL_X - SCROLLBAR_W - 2, spacerY + 1, 0xFF222244);
        mc.fontRenderer.drawStringWithShadow(text, x, y + 2, 0xFF7788BB);
    }

    private void drawScrollbar() {
        if (totalContentH <= viewportH) return;
        int trackX = guiLeft + GUI_W - SCROLLBAR_W - 2;
        int trackY = viewportTop;
        int trackH = viewportH;
        // Track background
        drawRect(trackX, trackY, trackX + SCROLLBAR_W, trackY + trackH, 0xFF222233);
        // Thumb
        int thumbH = Math.max(12, trackH * viewportH / totalContentH);
        int thumbY = trackY + (trackH - thumbH) * scrollY / Math.max(1, maxScroll());
        drawRect(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH, 0xFF6688CC);
    }

    // ── Tab visibility / button management ───────────────────────────────────

    @SuppressWarnings("unchecked")
    private void updateTabVisibility() {
        for (Object obj : buttonList) {
            GuiButton btn = (GuiButton) obj;

            boolean isClientContent = btn.id == BTN_USE_PREVIEW || btn.id == BTN_USE_CHAIN_DONE_MSG
                || btn.id == BTN_CHAIN_ACTIVATION_MODE
                || btn.id == BTN_SUPPRESS_INGAME_INFO
                || btn.id == BTN_HUD_ANIM_STYLE
                || btn.id == BTN_RENDER_STYLE
                || btn.id == BTN_BLOCK_SCROLL_ON_CHAIN_KEY
                || btn.id == BTN_SMART_TOOL_SWITCH_ENABLED
                || btn.id == BTN_SMART_TOOL_SWITCH_ACTIVATION_MODE
                || btn.id == BTN_SMART_TOOL_SWITCH_DURABILITY_SCORE
                || btn.id == BTN_SMART_TOOL_SWITCH_FULL_INVENTORY
                || btn.id == BTN_LOG_FUZZY_ENABLED;
            boolean isClientAction = btn.id == BTN_CLIENT_RELOAD || btn.id == BTN_CLIENT_SAVE
                || btn.id == BTN_OPEN_HUD_CONFIG;
            boolean isServerContent = btn.id == BTN_SERVER_DROP_TO_PLAYER || btn.id == BTN_SERVER_DROP_IMMEDIATELY
                || btn.id == BTN_SERVER_USE_PREVIEW
                || btn.id == BTN_SERVER_ENABLE_CACHED_CHAIN
                || btn.id == BTN_SERVER_SUPPRESS_HODGEPODGE_WARNINGS
                || btn.id == BTN_SERVER_ENABLE_CHAIN_CHUNK_LOADING
                || btn.id == BTN_SERVER_USE_CHUNK_CACHED_HARVEST
                || btn.id == BTN_SERVER_CRAZY_MODE
                || btn.id == BTN_SERVER_STOP_ON_UNBREAKABLE
                || btn.id == BTN_SERVER_XP_DROP_MODE
                || btn.id == BTN_SERVER_MERGE_XP_ORBS
                || btn.id == BTN_SERVER_ENABLE_BLOCK_SWAP
                || btn.id == BTN_SERVER_FIRE_BREAK_EVENT
                || btn.id == BTN_SERVER_USE_DUAL_FRONTIER_BFS
                || btn.id == BTN_SERVER_USE_PRIMITIVE_VISITED_SET
                || btn.id == BTN_SERVER_ENABLE_CHAIN_WATCHDOG
                || btn.id == BTN_SERVER_ENABLE_DROP_FALLBACK_CHAIN
                || btn.id == BTN_SERVER_ENABLE_MAIN_THREAD_GUARD
                || btn.id == BTN_SERVER_ENABLE_BUDGET_DEADLINE
                || btn.id == BTN_SERVER_ENABLE_CONFIG_VALIDATION
                || btn.id == BTN_SERVER_ENABLE_SAFE_REFLECTION
                || btn.id == BTN_SERVER_ENABLE_TOOL_BREAK_HANDOFF
                || btn.id == BTN_SERVER_LOG_FUZZY_ENABLED
                || btn.id == BTN_SERVER_NOTIFY_NEIGHBORS;
            boolean isServerAction = btn.id == BTN_SERVER_RELOAD || btn.id == BTN_SERVER_SAVE;

            if (isClientSyncButton(btn.id)) {
                // Buttons are drawn outside the scissor region, so require the
                // full icon inside the viewport to avoid spilling over the
                // header/footer of the panel.
                btn.visible = (activeTab == TAB_CLIENT) && isFullyInViewport(btn.yPosition);
                continue;
            }

            if (isClientContent || isClientAction) {
                btn.visible = (activeTab == TAB_CLIENT);
                // Also hide if scrolled out of the viewport
                if (isClientContent && btn.visible) {
                    btn.visible = isInViewport(btn.yPosition);
                }
            }
            if (isServerContent || isServerAction) {
                btn.visible = (activeTab == TAB_SERVER);
                if (isServerContent && btn.visible) {
                    btn.visible = isInViewport(btn.yPosition);
                }
            }
        }
    }

    /** Returns true if a row at screen-Y {@code y} (top edge) is at least partially visible. */
    private boolean isInViewport(int y) {
        return y + FIELD_H > viewportTop && y < viewportBottom;
    }

    /** Returns true if a control of height {@link #FIELD_H} at screen-Y {@code y} is entirely inside the viewport. */
    private boolean isFullyInViewport(int y) {
        return y >= viewportTop && y + FIELD_H <= viewportBottom;
    }

    /** Returns true if {@code id} belongs to a client-tab sync-to-server-max button. */
    private static boolean isClientSyncButton(int id) {
        return id >= BTN_CLIENT_SYNC_BASE && id < BTN_CLIENT_SYNC_BASE + ClientCapSyncTarget.values().length;
    }

    // ── Config I/O ────────────────────────────────────────────────────────────

    /**
     * Handles a click on a per-field sync button: fills the corresponding text
     * field with the server maximum. Nothing is persisted here — the player
     * confirms the value with the regular Apply/Save buttons.
     */
    private void onClientSyncClicked(ClientCapSyncTarget target) {
        GuiTextField field = clientFieldFor(target);
        if (field != null) {
            field.setText(String.valueOf(target.serverMax()));
        }
    }

    /** Text field on the client tab that displays {@code target}'s value. */
    private GuiTextField clientFieldFor(ClientCapSyncTarget target) {
        switch (target) {
            case BIG_RADIUS:
                return tfClientBigRadius;
            case BLOCK_LIMIT:
                return tfClientBlockLimit;
            case SMALL_RADIUS:
                return tfClientSmallRadius;
            case TUNNEL_WIDTH:
                return tfClientTunnelWidth;
            case PREVIEW_BIG_RADIUS:
                return tfPreviewBigRadius;
            case PREVIEW_BLOCK_LIMIT:
                return tfPreviewBlockLimit;
            case BLOCK_SWAP_RADIUS:
                return tfClientBlockSwapRadius;
            case BLOCK_SWAP_LIMIT:
                return tfClientBlockSwapLimit;
            case LOG_BIG_RADIUS:
                return tfClientLogBigRadius;
            case LOG_BLOCK_LIMIT:
                return tfClientLogBlockLimit;
            default:
                return null;
        }
    }

    private void applyAndSaveClientConfig() {
        Config.clientBigRadius = parseI(tfClientBigRadius, Config.clientBigRadius, 0);
        Config.clientBlockLimit = parseI(tfClientBlockLimit, Config.clientBlockLimit, 0);
        Config.clientSmallRadius = parseI(tfClientSmallRadius, Config.clientSmallRadius, 0);
        Config.clientTunnelWidth = parseI(tfClientTunnelWidth, Config.clientTunnelWidth, 0);
        Config.clientLogBigRadius = parseI(tfClientLogBigRadius, Config.clientLogBigRadius, 8);
        Config.clientLogBlockLimit = parseI(tfClientLogBlockLimit, Config.clientLogBlockLimit, 8);
        Config.previewBigRadius = parseI(tfPreviewBigRadius, Config.previewBigRadius, 0);
        Config.previewBlockLimit = parseI(tfPreviewBlockLimit, Config.previewBlockLimit, 0);
        Config.clientBlockSwapRadius = parseI(tfClientBlockSwapRadius, Config.clientBlockSwapRadius, 0);
        Config.clientBlockSwapLimit = parseI(tfClientBlockSwapLimit, Config.clientBlockSwapLimit, 0);
        Config.preferredTools = tfPreferredTools.getText()
            .trim();
        Config.clampClientMiningToServerCaps();
        Config.clampClientPreviewToServerCaps();
        Config.saveClientConfig();
        EZMiner.network.network.sendToServer(new PacketMinerConfig(Config.buildClientMinerConfigForSync()));
    }

    private void applyAndSaveServerConfig() {
        PacketSaveServerConfig packet = new PacketSaveServerConfig(
            parseI(tfServerBigRadius, serverValueForDisplay(Config.runtimeServerMaxBigRadius, Config.bigRadius), 0),
            parseI(tfServerBlockLimit, serverValueForDisplay(Config.runtimeServerMaxBlockLimit, Config.blockLimit), 0),
            parseI(
                tfServerSmallRadius,
                serverValueForDisplay(Config.runtimeServerMaxSmallRadius, Config.smallRadius),
                0),
            parseI(
                tfServerTunnelWidth,
                serverValueForDisplay(Config.runtimeServerMaxTunnelWidth, Config.tunnelWidth),
                0),
            parseI(tfBreakPerTick, Config.breakPerTick, 1),
            parseI(tfCachedBreakPerTick, Config.cachedBreakPerTick, 1),
            Config.dropImmediately,
            parseD(tfAddExhaustion, Config.addExhaustion),
            Config.dropToPlayer,
            Config.serverUsePreview,
            parseI(tfServerMaxPreviewRadius, Config.serverMaxPreviewBigRadius, 0),
            parseI(tfServerMaxPreviewLimit, Config.serverMaxPreviewBlockLimit, 0),
            parseD(tfMinesweeperCooldown, Config.minesweeperProbeCooldownSeconds),
            parseD(tfSudokuCooldown, Config.sudokuProbeCooldownSeconds),
            Config.enableCachedChain,
            parseI(tfSearchWorkerThreads, Config.searchWorkerThreads, 0),
            Config.suppressHodgepodgeWarnings,
            Config.enableChainChunkLoading,
            Config.useChunkCachedHarvest,
            Config.crazyMode,
            parseI(tfChainIdleTimeout, Config.chainIdleTimeoutSeconds, -1),
            parseI(tfChainIdleCountdown, Config.chainIdleCountdownSeconds, -1),
            Config.stopOnUnbreakable,
            parseI(tfChainCooldownTicks, Config.chainCooldownTicks, 0),
            Config.xpDropMode,
            Config.mergeXPOrbs,
            parseI(tfServerBlockSwapRadius, Config.blockSwapRadius, 0),
            parseI(tfServerBlockSwapLimit, Config.blockSwapLimit, 0),
            Config.enableBlockSwapMode,
            Config.fireBreakEvent);
        // Performance settings ride along as named fields (values are synced from the
        // server via PacketServerConfig, so this round-trips the server's own values
        // unless the OP changed them in this GUI session).
        packet.searchBudgetPerYield = parseI(tfSearchBudgetPerYield, Config.searchBudgetPerYield, 0);
        packet.useDualFrontierBfs = Config.useDualFrontierBfs;
        packet.notifyNeighborsOnChainBreak = Config.notifyNeighborsOnChainBreak;
        packet.usePrimitiveVisitedSet = Config.usePrimitiveVisitedSet;
        // Stability settings
        packet.enableChainWatchdog = Config.enableChainWatchdog;
        packet.enableDropFallbackChain = Config.enableDropFallbackChain;
        packet.enableMainThreadGuard = Config.enableMainThreadGuard;
        packet.enableBudgetDeadline = Config.enableBudgetDeadline;
        packet.enableConfigValidation = Config.enableConfigValidation;
        packet.enableSafeReflection = Config.enableSafeReflection;
        packet.chainWatchdogTimeoutTicks = parseI(tfChainWatchdogTimeoutTicks, Config.chainWatchdogTimeoutTicks, 20);
        packet.enableToolBreakHandoff = Config.enableToolBreakHandoff;
        packet.toolBreakHandoffTimeoutTicks = parseI(
            tfToolBreakHandoffTimeoutTicks,
            Config.toolBreakHandoffTimeoutTicks,
            1);
        packet.logBigRadius = parseI(
            tfServerLogBigRadius,
            serverValueForDisplay(Config.runtimeServerMaxLogBigRadius, Config.logBigRadius),
            8);
        packet.logBlockLimit = parseI(
            tfServerLogBlockLimit,
            serverValueForDisplay(Config.runtimeServerMaxLogBlockLimit, Config.logBlockLimit),
            8);
        packet.logFuzzyEnabled = Config.logFuzzyEnabled;
        // Prospecting settings
        packet.prospectProbeIntervalSeconds = parseD(tfProspectProbeInterval, Config.prospectProbeIntervalSeconds);
        packet.prospectMaxScanRadiusChunks = parseI(tfProspectMaxScanRadius, Config.prospectMaxScanRadiusChunks, 1);
        // Planting settings
        packet.plantRadius = parseI(tfPlantRadius, Config.plantRadius, 1);
        packet.plantMaxCount = parseI(tfPlantMaxCount, Config.plantMaxCount, 1);
        packet.lightGameCooldownSeconds = parseD(tfLightGameCooldown, Config.lightGameCooldownSeconds);
        // Item blacklist expression
        packet.blacklistExpression = tfServerBlacklist.getText()
            .trim();
        EZMiner.network.network.sendToServer(packet);
    }

    // ── GL scissor helper ─────────────────────────────────────────────────────

    /** Enables GL scissor test for the given GUI-space rectangle. */
    private void enableScissor(int x, int y, int w, int h) {
        // Use ScaledResolution so the scale factor is always correct,
        // including guiScale = 0 (auto) where manual detection was broken.
        ScaledResolution sr = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int factor = sr.getScaleFactor();
        int glX = x * factor;
        int glY = mc.displayHeight - (y + h) * factor;
        int glW = Math.max(0, w * factor);
        int glH = Math.max(0, h * factor);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(glX, glY, glW, glH);
    }

    // ── Static parse helpers ──────────────────────────────────────────────────

    private static int parseI(GuiTextField field, int fallback, int min) {
        try {
            return Math.max(
                min,
                Integer.parseInt(
                    field.getText()
                        .trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double parseD(GuiTextField field, double fallback) {
        try {
            return Double.parseDouble(
                field.getText()
                    .trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Returns the effective server-side value for display in the GUI server tab.
     * If the runtime-synced limit is still at its default sentinel ({@link Integer#MAX_VALUE}),
     * the client-local Config value is used as a fallback (e.g. before the first sync or in
     * single-player where both values match anyway).
     */
    private static int serverValueForDisplay(int runtimeValue, int localFallback) {
        return runtimeValue == Integer.MAX_VALUE ? localFallback : runtimeValue;
    }

    private static String boolLabel(String key, boolean value) {
        return firstLine(I18n.format(key)) + ": " + (value ? "§aON§r" : "§cOFF§r");
    }

    /** Compact display text when label is multi-line, full text otherwise. */
    private static String boolDisplayText(String key, boolean value) {
        return isMultiLineLabel(key) ? boolValue(value) : boolLabel(key, value);
    }

    private static String activationModeLabel() {
        String desc = Config.chainActivationMode == 0 ? I18n.format("ezminer.command.active_mode.desc.0")
            : I18n.format("ezminer.command.active_mode.desc.1");
        return firstLine(I18n.format("ezminer.config.chainActivationMode")) + ": " + desc;
    }

    private static String hudAnimStyleLabel() {
        String style;
        if (Config.hudAnimationStyle == 2) {
            style = I18n.format("ezminer.config.hudAnimStyle.off");
        } else if (Config.hudAnimationStyle == 1) {
            style = I18n.format("ezminer.config.hudAnimStyle.wave");
        } else {
            style = I18n.format("ezminer.config.hudAnimStyle.rainbow");
        }
        return firstLine(I18n.format("ezminer.config.hudAnimationStyle")) + ": §e" + style + "§r";
    }

    private static String renderStyleLabel() {
        final String key;
        switch (Config.renderStyle) {
            case 0:
                key = "ezminer.config.renderStyle.native";
                break;
            case 1:
                key = "ezminer.config.renderStyle.modern";
                break;
            case 2:
                key = "ezminer.config.renderStyle.rainbow";
                break;
            case 3:
                key = "ezminer.config.renderStyle.gradient";
                break;
            default: // 4 = Off (and any future values fall back to Off)
                key = "ezminer.config.renderStyle.off";
                break;
        }
        return firstLine(I18n.format("ezminer.config.renderStyle")) + ": §e" + I18n.format(key) + "§r";
    }

    private String xpDropModeLabel() {
        return firstLine(I18n.format("ezminer.config.xpDropMode")) + ": "
            + (Config.xpDropMode == 0 ? I18n.format("ezminer.config.xpDropMode.immediate")
                : I18n.format("ezminer.config.xpDropMode.delayed"));
    }

    private String xpDropModeValue() {
        return Config.xpDropMode == 0 ? I18n.format("ezminer.config.xpDropMode.immediate")
            : I18n.format("ezminer.config.xpDropMode.delayed");
    }

    private String xpDropModeDisplayText() {
        return isMultiLineLabel("ezminer.config.xpDropMode") ? xpDropModeValue() : xpDropModeLabel();
    }

    private static String smartToolSwitchActivationModeLabel() {
        String desc = Config.smartToolSwitchActivationMode == 0 ? I18n.format("ezminer.command.active_mode.desc.0")
            : I18n.format("ezminer.command.active_mode.desc.1");
        return firstLine(I18n.format("ezminer.config.smartToolSwitchActivationMode")) + ": " + desc;
    }

    private static String smartToolSwitchActivationModeValue() {
        return Config.smartToolSwitchActivationMode == 0 ? I18n.format("ezminer.command.active_mode.desc.0")
            : I18n.format("ezminer.command.active_mode.desc.1");
    }
}
