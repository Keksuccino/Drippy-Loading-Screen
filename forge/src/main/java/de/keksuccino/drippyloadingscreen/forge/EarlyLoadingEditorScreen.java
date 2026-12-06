package de.keksuccino.drippyloadingscreen.forge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import de.keksuccino.drippyloadingscreen.DrippyLoadingScreen;
import de.keksuccino.drippyloadingscreen.Options;
import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings.Setting;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Placement;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingProgress;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingTextures;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import de.keksuccino.drippyloadingscreen.earlyshared.util.ShortcutKeys;
import de.keksuccino.drippyloadingscreen.forge.EarlyLoadingEditorCanvas.EditorTexture;
import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.util.file.type.FileMediaType;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import de.keksuccino.fancymenu.util.rendering.ui.cursor.CursorHandler;
import de.keksuccino.fancymenu.util.resource.ResourceSource;
import de.keksuccino.fancymenu.util.resource.ResourceSourceType;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Editor for the early loading screen. It shows a live preview of the early window, rendered by the same code as the real early window, and lets
 * the user move, resize and configure its elements.<br>
 * Moving, resizing and nudging an element only previews the new values until the gesture is done, and saves them once then, because every saved
 * option rewrites the whole options file. Every change can get undone.
 */
public class EarlyLoadingEditorScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Component TITLE = Component.translatable("drippyloadingscreen.screen.early_loading_preview");
    private static final ResourceLocation MOJANG_LOGO_LOCATION = new ResourceLocation("minecraft", "textures/gui/title/mojangstudios.png");
    private static final ResourceSupplier<ITexture> MOJANG_LOGO_SUPPLIER = createBundledSupplier(MOJANG_LOGO_LOCATION);

    private static final long PREVIEW_MESSAGE_INTERVAL_NANOS = 2_000_000_000L;
    private static final int PREVIEW_MAX_MESSAGES = 6;
    private static final String[] PREVIEW_MESSAGES = {
            "Loading language providers",
            "Discovering mod files",
            "Loading bootstrap resources",
            "Launching minecraft",
            "Loading mods"
    };
    /** The loading phases the preview pretends to go through. */
    private static final PreviewPhase[] PREVIEW_PHASES = {
            new PreviewPhase("Discovering mods...", 0),
            new PreviewPhase("Mod Construction", 42),
            new PreviewPhase("Registry initialization", 0),
            new PreviewPhase("Common setup", 42),
            new PreviewPhase("Sided setup", 42),
            new PreviewPhase("Complete loading of 42 mods", 42)
    };
    private static final float PREVIEW_LOADING_SECONDS = 8.0f;
    private static final float PREVIEW_FINISHED_SECONDS = 1.5f;
    private static final int RESIZE_HANDLE_SIZE = 4;
    private static final float MIN_RESIZE_SIZE = 4.0f;
    private static final float ELEMENT_DRAG_CRUMPLE_ZONE = 3.0f;
    /** How close an element edge or center has to get to a guide to snap to it, in GUI pixels. */
    private static final float SNAP_DISTANCE = 4.0f;
    private static final int LARGE_NUDGE = 10;
    /** Nudged offsets get saved once no arrow key got pressed for this long. */
    private static final long NUDGE_SAVE_DELAY_MILLIS = 600L;
    private static final int MAX_UNDO_STEPS = 50;
    private static final float GRID_CONTRAST_THRESHOLD_CENTER = 1.04f;
    private static final float GRID_CONTRAST_THRESHOLD_NORMAL = 1.35f;
    private static final int PLACEHOLDER_FILL_COLOR = 0x40666666;
    private static final int PLACEHOLDER_OUTLINE_COLOR = 0x99FFFFFF;
    private static final int PLACEHOLDER_STRIPE_COLOR = 0x73FFFFFF;
    private static final int SNAP_GUIDE_COLOR = 0xFF00E1FF;

    private final EarlyLoadingEditorMenus menus = new EarlyLoadingEditorMenus(this);
    private final EarlyLoadingRenderer<EditorTexture> renderer = new EarlyLoadingRenderer<>();
    private final EarlyLoadingTextures<EditorTexture> textures = new EarlyLoadingTextures<>();
    private final Map<String, ResourceSupplier<ITexture>> textureSuppliers = new HashMap<>();
    private final Map<String, EditorTexture> loadedTextures = new HashMap<>();
    private final List<PreviewMessage> previewMessages = new ArrayList<>();
    private final List<LoggerMessage> loggerMessages = new ArrayList<>();
    private final List<ContextMenu> contextMenus = new ArrayList<>();
    private final EnumMap<SelectableElement, ContextMenu> elementContextMenus = new EnumMap<>(SelectableElement.class);
    /** Values that only get previewed for now and get saved when the current gesture is done, by option key. */
    private final Map<String, String> pendingValues = new LinkedHashMap<>();
    private final Deque<Map<String, String>> undoSteps = new ArrayDeque<>();
    private final Deque<Map<String, String>> redoSteps = new ArrayDeque<>();
    private final List<SnapGuide> snapGuides = new ArrayList<>();
    private EarlyLoadingOptions options;
    private EarlyLoadingProgress progress = new EarlyLoadingProgress();
    @Nullable
    private EarlyLoadingEditorMenus.ColorPreview colorPreview;
    @Nullable
    private EarlyLoadingEditorCanvas canvas;
    @Nullable
    private EarlyLoadingLayout layout;
    @Nullable
    private ContextMenu backgroundContextMenu;
    @Nullable
    private SelectableElement selectedElement;
    @Nullable
    private ResizeSession activeResize;
    @Nullable
    private MoveSession activeMove;
    @Nullable
    private PendingMove pendingMove;
    private long nudgeSaveAtMillis;

    private long lastFrameNanos;
    private long previewStartNanos;
    private long lastPreviewMessageNanos;

    private GridPalette cachedGridPalette;
    private int cachedGridBaseCenterColor = Integer.MIN_VALUE;
    private int cachedGridBaseNormalColor = Integer.MIN_VALUE;
    private int cachedGridBackgroundColor = Integer.MIN_VALUE;
    private boolean cachedGridBackgroundHasTexture;

    public EarlyLoadingEditorScreen() {
        super(TITLE);
        syncOptions();
    }

    @Override
    protected void init() {
        super.init();
        this.canvas = new EarlyLoadingEditorCanvas(this.font);
        syncOptions();
        rebuildContextMenus();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.nudgeSaveAtMillis > 0L && Util.getMillis() >= this.nudgeSaveAtMillis) {
            savePendingValues();
        }
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (this.canvas == null) {
            return;
        }
        // Other GUI rendering can leave blending disabled
        RenderSystem.enableBlend();
        long now = Util.getNanos();
        StartupStatus status = updateProgressSimulation(now);
        updatePreviewMessages(now);
        updateTextures();

        int guiScale = Math.max(1, (int) Math.round(this.minecraft.getWindow().getGuiScale()));
        Viewport viewport = new Viewport(this.width, this.height, guiScale);
        int backgroundColor = this.options.backgroundColor(this.minecraft.options.darkMojangStudiosBackground().get());
        EarlyLoadingRenderer.Frame<EditorTexture> frame = new EarlyLoadingRenderer.Frame<>(this.options, viewport, this.textures, backgroundColor, this.progress, status, this.loggerMessages, true, now);
        this.canvas.setGraphics(graphics);
        // The grid sits between the background and the elements
        this.layout = this.renderer.render(this.canvas, frame, () -> renderEditorGrid(graphics, backgroundColor));

        renderPlaceholders(graphics);
        renderSnapGuides(graphics);
        renderElementHoverIndicators(graphics, mouseX, mouseY);
        renderGestureHint(graphics);
        updateCursorForResizeHandles(mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            if (tryBeginResize(mouseX, mouseY)) {
                return true;
            }
            SelectableElement hit = hitTestElement(mouseX, mouseY);
            if (hit != null) {
                setSelectedElement(hit);
                prepareMoveSession(hit, mouseX, mouseY);
                if (!isAnyContextMenuHovered()) {
                    closeAllContextMenus();
                }
                return true;
            }
            setSelectedElement(null);
        }
        if (button == 1 && openContextMenuAt(mouseX, mouseY)) {
            return true;
        }
        if (button == 0 && !isAnyContextMenuHovered()) {
            closeAllContextMenus();
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0) {
            if (this.activeResize != null) {
                handleResizeDrag(mouseX, mouseY, Screen.hasShiftDown(), !Screen.hasAltDown());
                return true;
            }
            ensureMoveSessionStarted(mouseX, mouseY);
            if (this.activeMove != null) {
                handleMoveDrag(mouseX, mouseY, !Screen.hasAltDown());
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && (this.activeResize != null || this.activeMove != null || this.pendingMove != null)) {
            this.activeResize = null;
            this.activeMove = null;
            this.pendingMove = null;
            this.snapGuides.clear();
            savePendingValues();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean shiftDown = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        // macOS uses Command for shortcuts and the other platforms Control.
        // Windows reports AltGr as Control and Alt, so shortcuts ignore key presses with Alt to not fire while typing characters with AltGr
        if ((modifiers & (Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL)) != 0 && (modifiers & GLFW.GLFW_MOD_ALT) == 0) {
            int shortcutKey = ShortcutKeys.resolve(keyCode, GLFW.glfwGetKeyName(keyCode, scanCode));
            if (shortcutKey == GLFW.GLFW_KEY_Z) {
                if (shiftDown) {
                    redo();
                } else {
                    undo();
                }
                return true;
            }
            if (shortcutKey == GLFW.GLFW_KEY_Y) {
                redo();
                return true;
            }
        }
        if (this.selectedElement != null && this.activeMove == null && this.activeResize == null) {
            int distance = shiftDown ? LARGE_NUDGE : 1;
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                nudgeSelectedElement(-distance, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                nudgeSelectedElement(distance, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                nudgeSelectedElement(0, -distance);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                nudgeSelectedElement(0, distance);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        super.removed();
        savePendingValues();
        closeAllContextMenus();
        this.renderer.close();
        this.textureSuppliers.clear();
        this.loadedTextures.clear();
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Options, undo and redo
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * Reads the options again, with the same parser the early window uses, so the preview shows what the early window will show. Values of the
     * current gesture and the color that is getting picked right now get previewed instead of their saved values.
     */
    private void syncOptions() {
        Map<String, String> overrides = new HashMap<>(this.pendingValues);
        EarlyLoadingEditorMenus.ColorPreview preview = this.colorPreview;
        if (preview != null) {
            overrides.put(preview.key(), preview.hex());
        }
        this.options = EarlyLoadingOptionsParser.parse(DrippyLoadingScreen.getOptions().getEarlyLoadingValues(overrides));
    }

    /**
     * Runs the option change as one undo step and updates the preview.
     */
    void applyOptionChange(@NotNull Runnable change) {
        savePendingValues();
        Map<String, String> before = savedValues();
        change.run();
        if (!savedValues().equals(before)) {
            pushUndoStep(before);
        }
        syncOptions();
    }

    /**
     * Shows the given color in the preview instead of the saved color of its option, or stops doing that if {@code null}.
     */
    void previewColor(@Nullable EarlyLoadingEditorMenus.ColorPreview preview) {
        this.colorPreview = preview;
        syncOptions();
    }

    /**
     * The current early loading options, as the early window would read them.
     */
    @NotNull
    EarlyLoadingOptions options() {
        return this.options;
    }

    /**
     * The current layout of the preview, or {@code null} before the first frame.
     */
    @Nullable
    EarlyLoadingLayout layout() {
        return this.layout;
    }

    private static Map<String, String> savedValues() {
        return DrippyLoadingScreen.getOptions().getEarlyLoadingValues(null);
    }

    private void pushUndoStep(Map<String, String> values) {
        this.undoSteps.push(values);
        if (this.undoSteps.size() > MAX_UNDO_STEPS) {
            this.undoSteps.removeLast();
        }
        this.redoSteps.clear();
    }

    boolean canUndo() {
        return !this.undoSteps.isEmpty() || !this.pendingValues.isEmpty();
    }

    boolean canRedo() {
        return !this.redoSteps.isEmpty();
    }

    void undo() {
        savePendingValues();
        if (this.undoSteps.isEmpty()) {
            return;
        }
        this.redoSteps.push(savedValues());
        restoreValues(this.undoSteps.pop());
    }

    void redo() {
        savePendingValues();
        if (this.redoSteps.isEmpty()) {
            return;
        }
        this.undoSteps.push(savedValues());
        restoreValues(this.redoSteps.pop());
    }

    private void restoreValues(Map<String, String> values) {
        Options drippyOptions = DrippyLoadingScreen.getOptions();
        values.forEach(drippyOptions::setEarlyLoadingValue);
        syncOptions();
        // Some menu entries show the value they had when the menu got built
        closeAllContextMenus();
        rebuildContextMenus();
    }

    /**
     * Resets all early loading options to their defaults, as one undo step.
     */
    void resetAllOptions() {
        applyOptionChange(() -> {
            Options drippyOptions = DrippyLoadingScreen.getOptions();
            for (Setting<?> setting : EarlyLoadingSettings.all()) {
                drippyOptions.setEarlyLoadingValue(setting.key(), String.valueOf(setting.defaultValue()));
            }
        });
        closeAllContextMenus();
        rebuildContextMenus();
    }

    /**
     * Resets position and size of the element to their defaults, as one undo step.
     */
    void resetPlacement(@NotNull SelectableElement element) {
        PlacementSettings settings = placementSettings(element);
        applyOptionChange(() -> {
            Options drippyOptions = DrippyLoadingScreen.getOptions();
            for (Setting<Integer> setting : settings.all()) {
                drippyOptions.setEarlyLoadingValue(setting.key(), String.valueOf(setting.defaultValue()));
            }
        });
    }

    /**
     * Previews the value until the current gesture is done.
     */
    private void setPendingValue(Setting<Integer> setting, int value) {
        this.pendingValues.put(setting.key(), Integer.toString(value));
    }

    /**
     * Saves the values of the current gesture.
     */
    private void savePendingValues() {
        this.nudgeSaveAtMillis = 0L;
        if (this.pendingValues.isEmpty()) {
            return;
        }
        Map<String, String> values = new LinkedHashMap<>(this.pendingValues);
        this.pendingValues.clear();
        Options drippyOptions = DrippyLoadingScreen.getOptions();
        values.forEach(drippyOptions::setEarlyLoadingValue);
        syncOptions();
    }

    /**
     * Starts a gesture that previews its values until it's done: saves what is still pending and remembers the current values as undo step.
     */
    private void beginGesture() {
        savePendingValues();
        pushUndoStep(savedValues());
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Preview state
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * The preview has no actual loading progress, so it loops through a fake game start: the bar fills up while it goes through the usual
     * loading phases, then stays full for a moment.
     */
    private StartupStatus updateProgressSimulation(long now) {
        float deltaSeconds = (this.lastFrameNanos == 0L) ? 0.0f : (now - this.lastFrameNanos) / 1_000_000_000f;
        this.lastFrameNanos = now;
        if (this.previewStartNanos == 0L) {
            this.previewStartNanos = now;
        }
        float seconds = (now - this.previewStartNanos) / 1_000_000_000f;
        if (seconds >= PREVIEW_LOADING_SECONDS + PREVIEW_FINISHED_SECONDS) {
            this.previewStartNanos = now;
            this.progress = new EarlyLoadingProgress();
            seconds = 0.0f;
        }
        float target = Math.min(1.0f, seconds / PREVIEW_LOADING_SECONDS);
        this.progress.update(target, deltaSeconds);
        float phasePosition = Math.min(PREVIEW_PHASES.length - 0.0001f, target * PREVIEW_PHASES.length);
        PreviewPhase phase = PREVIEW_PHASES[(int) phasePosition];
        int step = (phase.steps() > 0) ? Math.round((phasePosition - (int) phasePosition) * phase.steps()) : -1;
        int eta = (int) Math.ceil((1.0f - target) * PREVIEW_LOADING_SECONDS);
        return new StartupStatus(target, phase.name(), step, (phase.steps() > 0) ? phase.steps() : -1, eta);
    }

    /**
     * Adds a fake message to the logger overlay every few seconds and collects the messages for the renderer, the newest first.
     */
    private void updatePreviewMessages(long now) {
        if (this.previewMessages.isEmpty() || (now - this.lastPreviewMessageNanos) >= PREVIEW_MESSAGE_INTERVAL_NANOS) {
            String text = this.previewMessages.isEmpty() ? PREVIEW_MESSAGES[0] : PREVIEW_MESSAGES[ThreadLocalRandom.current().nextInt(PREVIEW_MESSAGES.length)];
            this.previewMessages.add(new PreviewMessage(text, now));
            this.lastPreviewMessageNanos = now;
            if (this.previewMessages.size() > PREVIEW_MAX_MESSAGES) {
                this.previewMessages.remove(0);
            }
        }
        this.loggerMessages.clear();
        for (int i = this.previewMessages.size() - 1; i >= 0; i--) {
            PreviewMessage message = this.previewMessages.get(i);
            this.loggerMessages.add(new LoggerMessage(message.text(), (int) ((now - message.createdAtNanos()) / 1_000_000L)));
        }
    }

    private void updateTextures() {
        EarlyLoadingOptions current = this.options;
        this.textures.setBackground(fetchTexture(current.backgroundTexturePath()));
        // Like the early window, the logo falls back to Minecraft's logo when it has no image
        EditorTexture logo = fetchTexture(current.logo().texturePath());
        if (logo != null) {
            this.textures.setLogo(logo, false);
        } else {
            this.textures.setLogo(fetchTexture(MOJANG_LOGO_LOCATION.toString(), MOJANG_LOGO_SUPPLIER), true);
        }
        this.textures.setBarBackground(fetchTexture(current.bar().backgroundTexturePath()));
        this.textures.setBarProgress(fetchTexture(current.bar().progressTexturePath()));
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            this.textures.setWatermark(corner, fetchTexture(current.watermark(corner).texturePath()));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingOptions.UsageIndicatorOptions indicator = current.usageIndicator(type);
            this.textures.setUsageIndicatorBackground(type, fetchTexture(indicator.backgroundTexturePath()));
            this.textures.setUsageIndicatorFill(type, fetchTexture(indicator.fillTexturePath()));
        }
    }

    /**
     * The loaded texture of the image path, or {@code null} if it has no image or the image isn't loaded yet.
     */
    @Nullable
    EditorTexture fetchTexture(@Nullable String path) {
        if (path == null) {
            return null;
        }
        return fetchTexture(path, this.textureSuppliers.computeIfAbsent(path, EarlyLoadingEditorMenus::createRawImageSupplier));
    }

    /**
     * Textures stay cached once they are loaded, so the preview doesn't look them up again every frame.
     */
    @Nullable
    private EditorTexture fetchTexture(@NotNull String key, @NotNull ResourceSupplier<ITexture> supplier) {
        EditorTexture loaded = this.loadedTextures.get(key);
        if (loaded != null) {
            return loaded;
        }
        ITexture texture = supplier.get();
        if (texture == null || !texture.isReady()) {
            return null;
        }
        ResourceLocation location = texture.getResourceLocation();
        if (location == null) {
            return null;
        }
        loaded = new EditorTexture(location, Math.max(1, texture.getWidth()), Math.max(1, texture.getHeight()));
        this.loadedTextures.put(key, loaded);
        return loaded;
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Editor overlays
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    private void renderEditorGrid(GuiGraphics graphics, int backgroundColor) {
        if (!FancyMenu.getOptions().showLayoutEditorGrid.getValue()) {
            return;
        }
        GridPalette gridPalette = getOrUpdateGridPalette(backgroundColor);
        int centerColor = gridPalette.centerColor();
        int normalColor = gridPalette.normalColor();

        float scale = UIBase.calculateFixedRenderScale(1.0f);
        int scaledWidth = (int) ((float) this.width / scale);
        int scaledHeight = (int) ((float) this.height / scale);

        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0f);

        int gridSize = FancyMenu.getOptions().layoutEditorGridSize.getValue();
        int lineThickness = 1;

        graphics.fill((scaledWidth / 2) - 1, 0, (scaledWidth / 2) + 1, scaledHeight, centerColor);

        int linesVerticalToLeftPosX = (scaledWidth / 2) - gridSize - 1;
        while (linesVerticalToLeftPosX > 0) {
            graphics.fill(linesVerticalToLeftPosX, 0, linesVerticalToLeftPosX + lineThickness, scaledHeight, normalColor);
            linesVerticalToLeftPosX -= gridSize;
        }

        int linesVerticalToRightPosX = (scaledWidth / 2) + gridSize;
        while (linesVerticalToRightPosX < scaledWidth) {
            graphics.fill(linesVerticalToRightPosX, 0, linesVerticalToRightPosX + lineThickness, scaledHeight, normalColor);
            linesVerticalToRightPosX += gridSize;
        }

        graphics.fill(0, (scaledHeight / 2) - 1, scaledWidth, (scaledHeight / 2) + 1, centerColor);

        int linesHorizontalToTopPosY = (scaledHeight / 2) - gridSize - 1;
        while (linesHorizontalToTopPosY > 0) {
            graphics.fill(0, linesHorizontalToTopPosY, scaledWidth, linesHorizontalToTopPosY + lineThickness, normalColor);
            linesHorizontalToTopPosY -= gridSize;
        }

        int linesHorizontalToBottomPosY = (scaledHeight / 2) + gridSize;
        while (linesHorizontalToBottomPosY < scaledHeight) {
            graphics.fill(0, linesHorizontalToBottomPosY, scaledWidth, linesHorizontalToBottomPosY + lineThickness, normalColor);
            linesHorizontalToBottomPosY += gridSize;
        }

        graphics.pose().popPose();
    }

    private GridPalette getOrUpdateGridPalette(int backgroundColor) {
        int baseCenter = UIBase.getUITheme().layout_editor_grid_color_center.getColorInt();
        int baseNormal = UIBase.getUITheme().layout_editor_grid_color_normal.getColorInt();
        boolean hasTexture = this.textures.background() != null;
        if ((this.cachedGridPalette == null)
                || (baseCenter != this.cachedGridBaseCenterColor)
                || (baseNormal != this.cachedGridBaseNormalColor)
                || (backgroundColor != this.cachedGridBackgroundColor)
                || (hasTexture != this.cachedGridBackgroundHasTexture)) {
            this.cachedGridPalette = buildGridPalette(baseCenter, baseNormal, backgroundColor, hasTexture);
            this.cachedGridBaseCenterColor = baseCenter;
            this.cachedGridBaseNormalColor = baseNormal;
            this.cachedGridBackgroundColor = backgroundColor;
            this.cachedGridBackgroundHasTexture = hasTexture;
        }
        return this.cachedGridPalette;
    }

    /**
     * The grid colors of the UI theme can be hard to see on the plain background color, so they get inverted then. Background images are too busy
     * for this, so the grid keeps its theme colors on them.
     */
    private static GridPalette buildGridPalette(int centerColor, int normalColor, int backgroundColor, boolean hasTexture) {
        if (hasTexture) {
            return new GridPalette(centerColor, normalColor);
        }
        int adjustedCenter = adjustGridColorForContrast(centerColor, backgroundColor, GRID_CONTRAST_THRESHOLD_CENTER);
        int adjustedNormal = adjustGridColorForContrast(normalColor, backgroundColor, GRID_CONTRAST_THRESHOLD_NORMAL);
        return new GridPalette(adjustedCenter, adjustedNormal);
    }

    private static int adjustGridColorForContrast(int gridColor, int backgroundColor, float threshold) {
        return (blendedContrastRatio(backgroundColor, gridColor) < threshold) ? invertGridColor(gridColor) : gridColor;
    }

    private static float blendedContrastRatio(int backgroundColor, int gridColor) {
        float backgroundLuminance = computeLuminance(FastColor.ARGB32.red(backgroundColor) / 255.0f, FastColor.ARGB32.green(backgroundColor) / 255.0f, FastColor.ARGB32.blue(backgroundColor) / 255.0f);
        float alpha = FastColor.ARGB32.alpha(gridColor) / 255.0f;
        float gridLuminance = computeLuminance(
                blendChannel(FastColor.ARGB32.red(backgroundColor) / 255.0f, FastColor.ARGB32.red(gridColor) / 255.0f, alpha),
                blendChannel(FastColor.ARGB32.green(backgroundColor) / 255.0f, FastColor.ARGB32.green(gridColor) / 255.0f, alpha),
                blendChannel(FastColor.ARGB32.blue(backgroundColor) / 255.0f, FastColor.ARGB32.blue(gridColor) / 255.0f, alpha));
        float lighter = Math.max(backgroundLuminance, gridLuminance);
        float darker = Math.min(backgroundLuminance, gridLuminance);
        return (lighter + 0.05f) / (darker + 0.05f);
    }

    private static float computeLuminance(float red, float green, float blue) {
        return 0.2126f * red + 0.7152f * green + 0.0722f * blue;
    }

    private static float blendChannel(float background, float grid, float alpha) {
        return background + ((grid - background) * alpha);
    }

    private static int invertGridColor(int color) {
        return FastColor.ARGB32.color(FastColor.ARGB32.alpha(color), 255 - FastColor.ARGB32.red(color), 255 - FastColor.ARGB32.green(color), 255 - FastColor.ARGB32.blue(color));
    }

    /**
     * Hidden elements and watermarks without image get a striped overlay, so they stay visible and editable in the preview.
     */
    private void renderPlaceholders(GuiGraphics graphics) {
        if (this.layout == null) {
            return;
        }
        for (SelectableElement element : SelectableElement.values()) {
            Rect rect = getElementRect(element);
            if (rect != null && needsPlaceholder(element)) {
                drawPlaceholderOverlay(graphics, rect);
            }
        }
    }

    private boolean needsPlaceholder(SelectableElement element) {
        return switch (element) {
            case LOGO -> this.options.logo().hidden();
            case PROGRESS_BAR -> this.options.bar().hidden();
            case LOGGER -> this.options.logger().hidden();
            case CPU_INDICATOR, MEMORY_INDICATOR -> this.options.usageIndicator(element.usageIndicator()).hidden();
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> this.textures.watermark(element.watermarkCorner()) == null;
        };
    }

    private void drawPlaceholderOverlay(GuiGraphics graphics, Rect rect) {
        if (rect.width() <= 1.0f || rect.height() <= 1.0f) {
            return;
        }
        int left = Math.round(rect.x());
        int top = Math.round(rect.y());
        int right = Math.max(left + 1, Math.round(rect.right()));
        int bottom = Math.max(top + 1, Math.round(rect.bottom()));
        graphics.fill(left, top, right, bottom, PLACEHOLDER_FILL_COLOR);
        drawOutline(graphics, left, top, right, bottom, PLACEHOLDER_OUTLINE_COLOR);
        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().pushPose();
        graphics.pose().translate(rect.centerX(), rect.centerY(), 0.0f);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(-45.0f));
        float span = (float) Math.hypot(rect.width(), rect.height()) + 20.0f;
        float stripeSpacing = 10.0f;
        float stripeThickness = 3.0f;
        for (float offset = -span; offset <= span; offset += stripeSpacing) {
            graphics.fill(Math.round(offset - stripeThickness / 2.0f), Math.round(-span), Math.round(offset + stripeThickness / 2.0f), Math.round(span), PLACEHOLDER_STRIPE_COLOR);
        }
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private static void drawOutline(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
    }

    private void renderSnapGuides(GuiGraphics graphics) {
        for (SnapGuide guide : this.snapGuides) {
            int position = Math.round(guide.position());
            if (guide.vertical()) {
                graphics.fill(position, 0, position + 1, this.height, SNAP_GUIDE_COLOR);
            } else {
                graphics.fill(0, position, this.width, position + 1, SNAP_GUIDE_COLOR);
            }
        }
    }

    private void renderElementHoverIndicators(GuiGraphics graphics, double mouseX, double mouseY) {
        int hoverColor = UIBase.getUITheme().layout_editor_element_border_color_normal.getColorInt();
        int selectedColor = UIBase.getUITheme().layout_editor_element_border_color_selected.getColorInt();
        for (SelectableElement element : SelectableElement.values()) {
            Rect rect = getElementRect(element);
            if (rect == null) {
                continue;
            }
            boolean selected = element == this.selectedElement;
            ContextMenu menu = this.elementContextMenus.get(element);
            boolean menuOpen = menu != null && menu.isOpen();
            if (!selected && !menuOpen && !isElementHovered(element, mouseX, mouseY)) {
                continue;
            }
            int color = selected ? selectedColor : hoverColor;
            drawEditorHoverBorder(graphics, rect, color);
            if (selected && element.isResizable()) {
                drawResizeHandles(graphics, rect, color);
            }
        }
    }

    /**
     * Tells what the modifier keys do while an element gets moved or resized.
     */
    private void renderGestureHint(GuiGraphics graphics) {
        Component hint;
        if (this.activeResize != null) {
            hint = Component.translatable("drippyloadingscreen.early_loading.editor.resize_hint");
        } else if (this.activeMove != null) {
            hint = Component.translatable("drippyloadingscreen.early_loading.editor.move_hint");
        } else {
            return;
        }
        int hintWidth = this.font.width(hint);
        drawStringWithBackdrop(graphics, hint, (this.width - hintWidth) / 2, this.height - this.font.lineHeight - 6, hintWidth, 0xFFFFFFFF);
    }

    /**
     * The GUI of this Minecraft version has no text with backdrop yet, so this draws it like the one of later versions: on the background color of
     * the chat, which the player can change in the accessibility settings.
     */
    private void drawStringWithBackdrop(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        int backgroundColor = this.minecraft.options.getBackgroundColor(0.0F);
        if (backgroundColor != 0) {
            graphics.fill(x - 2, y - 2, x + width + 2, y + this.font.lineHeight + 2, FastColor.ARGB32.multiply(backgroundColor, color));
        }
        graphics.drawString(this.font, text, x, y, color, true);
    }

    private static void drawEditorHoverBorder(GuiGraphics graphics, Rect rect, int color) {
        int left = Math.round(rect.x());
        int top = Math.round(rect.y());
        int right = Math.round(rect.right());
        int bottom = Math.round(rect.bottom());
        if ((right - left) < 2 || (bottom - top) < 2) {
            return;
        }
        graphics.fill(left + 1, top, right - 1, top + 1, color);
        graphics.fill(left + 1, bottom - 1, right - 1, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
    }

    private static void drawResizeHandles(GuiGraphics graphics, Rect rect, int color) {
        for (ResizeHandle handle : ResizeHandle.values()) {
            int centerX = Math.round(handle.x(rect));
            int centerY = Math.round(handle.y(rect));
            int half = RESIZE_HANDLE_SIZE / 2;
            graphics.fill(centerX - half, centerY - half, centerX + half, centerY + half, color);
        }
    }

    private void updateCursorForResizeHandles(double mouseX, double mouseY) {
        if (this.selectedElement == null || !this.selectedElement.isResizable()) {
            return;
        }
        Rect rect = getElementRect(this.selectedElement);
        ResizeHandle handle = (rect != null) ? detectHandle(rect, mouseX, mouseY) : null;
        if (handle != null) {
            CursorHandler.setClientTickCursor(handle.cursor());
        }
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Selecting, moving and resizing elements
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * Where the element is in the preview, in GUI pixels, or {@code null} if it isn't in the preview right now.
     */
    @Nullable
    private Rect getElementRect(SelectableElement element) {
        if (this.layout == null) {
            return null;
        }
        return switch (element) {
            case LOGO -> this.layout.logo();
            case PROGRESS_BAR -> this.layout.bar();
            case LOGGER -> this.layout.logger();
            case CPU_INDICATOR, MEMORY_INDICATOR -> this.layout.usageIndicator(element.usageIndicator());
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> this.layout.watermark(element.watermarkCorner());
        };
    }

    /**
     * The text below a bar is clickable too, because bars can be very thin.
     */
    @Nullable
    private Rect getElementTextRect(SelectableElement element) {
        if (this.layout == null) {
            return null;
        }
        return switch (element) {
            case PROGRESS_BAR -> this.layout.barText();
            case CPU_INDICATOR, MEMORY_INDICATOR -> this.layout.usageIndicatorText(element.usageIndicator());
            default -> null;
        };
    }

    private boolean isElementHovered(SelectableElement element, double mouseX, double mouseY) {
        Rect rect = getElementRect(element);
        Rect textRect = getElementTextRect(element);
        return (rect != null && rect.contains(mouseX, mouseY)) || (textRect != null && textRect.contains(mouseX, mouseY));
    }

    @Nullable
    private SelectableElement hitTestElement(double mouseX, double mouseY) {
        for (SelectableElement element : SelectableElement.HIT_TEST_ORDER) {
            if (isElementHovered(element, mouseX, mouseY)) {
                return element;
            }
        }
        return null;
    }

    private void setSelectedElement(@Nullable SelectableElement element) {
        if (this.selectedElement == element) {
            return;
        }
        savePendingValues();
        this.selectedElement = element;
        this.activeResize = null;
        this.activeMove = null;
        this.pendingMove = null;
        this.snapGuides.clear();
    }

    private boolean tryBeginResize(double mouseX, double mouseY) {
        if (this.selectedElement == null || !this.selectedElement.isResizable()) {
            return false;
        }
        Rect rect = getElementRect(this.selectedElement);
        if (rect == null) {
            return false;
        }
        ResizeHandle handle = detectHandle(rect, mouseX, mouseY);
        if (handle == null) {
            return false;
        }
        this.activeMove = null;
        this.pendingMove = null;
        beginGesture();
        this.activeResize = new ResizeSession(this.selectedElement, handle, rect);
        closeAllContextMenus();
        return true;
    }

    private void prepareMoveSession(SelectableElement element, double mouseX, double mouseY) {
        Rect rect = getElementRect(element);
        this.activeResize = null;
        this.activeMove = null;
        this.pendingMove = null;
        if (rect == null) {
            return;
        }
        float x = (float) mouseX;
        float y = (float) mouseY;
        this.pendingMove = new PendingMove(element, x, y, x - rect.x(), y - rect.y(), rect.width(), rect.height());
    }

    /**
     * Moving only starts once the mouse got dragged a bit, so clicking an element to select it doesn't move it by accident.
     */
    private void ensureMoveSessionStarted(double mouseX, double mouseY) {
        PendingMove pending = this.pendingMove;
        if (pending == null) {
            return;
        }
        if (Math.abs((float) mouseX - pending.initialMouseX()) < ELEMENT_DRAG_CRUMPLE_ZONE && Math.abs((float) mouseY - pending.initialMouseY()) < ELEMENT_DRAG_CRUMPLE_ZONE) {
            return;
        }
        beginGesture();
        this.activeMove = new MoveSession(pending.element(), pending.grabOffsetX(), pending.grabOffsetY(), pending.width(), pending.height());
        this.pendingMove = null;
    }

    @Nullable
    private static ResizeHandle detectHandle(Rect rect, double mouseX, double mouseY) {
        int half = RESIZE_HANDLE_SIZE / 2;
        for (ResizeHandle handle : ResizeHandle.values()) {
            if (Math.abs(mouseX - handle.x(rect)) <= half && Math.abs(mouseY - handle.y(rect)) <= half) {
                return handle;
            }
        }
        return null;
    }

    private void handleResizeDrag(double mouseX, double mouseY, boolean keepAspectRatio, boolean snap) {
        ResizeSession session = this.activeResize;
        if (session == null || this.layout == null) {
            return;
        }
        this.snapGuides.clear();
        float x = Mth.clamp((float) mouseX, 0.0f, this.layout.width());
        float y = Mth.clamp((float) mouseY, 0.0f, this.layout.height());
        if (snap && !keepAspectRatio) {
            if (session.handle().adjustsLeft() || session.handle().adjustsRight()) {
                x = snapToGuide(x, verticalGuides(session.element()), true);
            }
            if (session.handle().adjustsTop() || session.handle().adjustsBottom()) {
                y = snapToGuide(y, horizontalGuides(session.element()), false);
            }
        }
        Rect initial = session.initial();
        float left = initial.x();
        float top = initial.y();
        float right = initial.right();
        float bottom = initial.bottom();
        if (session.handle().adjustsLeft()) {
            left = Math.min(x, initial.right() - MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsRight()) {
            right = Math.max(x, left + MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsTop()) {
            top = Math.min(y, initial.bottom() - MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsBottom()) {
            bottom = Math.max(y, top + MIN_RESIZE_SIZE);
        }
        Rect resized = new Rect(left, top, right - left, bottom - top);
        if (keepAspectRatio) {
            resized = lockAspectRatio(resized, session);
        }
        applyElementRect(session.element(), resized, true);
    }

    /**
     * Keeps the aspect ratio the element had when resizing started. The edges the dragged handle doesn't move stay where they are.
     */
    private Rect lockAspectRatio(Rect rect, ResizeSession session) {
        Rect initial = session.initial();
        float aspect = Math.max(MIN_RESIZE_SIZE, initial.width()) / Math.max(MIN_RESIZE_SIZE, initial.height());
        if (!Float.isFinite(aspect) || aspect <= 0.0f || this.layout == null) {
            return rect;
        }
        ResizeHandle handle = session.handle();
        boolean adjustsWidth = handle.adjustsLeft() || handle.adjustsRight();
        boolean adjustsHeight = handle.adjustsTop() || handle.adjustsBottom();
        float width = rect.width();
        float height = rect.height();
        if (adjustsWidth && (!adjustsHeight || Math.abs(height * aspect - width) >= Math.abs(width / aspect - height))) {
            height = width / aspect;
        } else {
            width = height * aspect;
        }
        width = Mth.clamp(width, MIN_RESIZE_SIZE, this.layout.width());
        height = Mth.clamp(height, MIN_RESIZE_SIZE, this.layout.height());
        float x = handle.adjustsLeft() ? rect.right() - width : (handle.adjustsRight() ? rect.x() : rect.x() + (rect.width() - width) / 2.0f);
        float y = handle.adjustsTop() ? rect.bottom() - height : (handle.adjustsBottom() ? rect.y() : rect.y() + (rect.height() - height) / 2.0f);
        x = Mth.clamp(x, 0.0f, Math.max(0.0f, this.layout.width() - width));
        y = Mth.clamp(y, 0.0f, Math.max(0.0f, this.layout.height() - height));
        return new Rect(x, y, width, height);
    }

    private void handleMoveDrag(double mouseX, double mouseY, boolean snap) {
        MoveSession session = this.activeMove;
        if (session == null || this.layout == null) {
            return;
        }
        this.snapGuides.clear();
        float left = Mth.clamp((float) mouseX - session.grabOffsetX(), 0.0f, Math.max(0.0f, this.layout.width() - session.width()));
        float top = Mth.clamp((float) mouseY - session.grabOffsetY(), 0.0f, Math.max(0.0f, this.layout.height() - session.height()));
        if (snap) {
            left += snapOffset(new float[]{left, left + centerOffset(session.width()), left + session.width()}, verticalGuides(session.element()), true);
            top += snapOffset(new float[]{top, top + centerOffset(session.height()), top + session.height()}, horizontalGuides(session.element()), false);
        }
        applyElementRect(session.element(), new Rect(left, top, session.width(), session.height()), false);
    }

    /**
     * The X positions elements snap to: the window edges and center, and the edges and centers of all other elements.
     */
    private List<Float> verticalGuides(SelectableElement movingElement) {
        List<Float> guides = new ArrayList<>(List.of(0.0f, centerOffset(this.width), (float) this.width));
        for (SelectableElement element : SelectableElement.values()) {
            Rect rect = (element != movingElement) ? getElementRect(element) : null;
            if (rect != null) {
                guides.add(rect.x());
                guides.add(rect.x() + centerOffset(rect.width()));
                guides.add(rect.right());
            }
        }
        return guides;
    }

    /**
     * The Y positions elements snap to: the window edges and center, and the edges and centers of all other elements.
     */
    private List<Float> horizontalGuides(SelectableElement movingElement) {
        List<Float> guides = new ArrayList<>(List.of(0.0f, centerOffset(this.height), (float) this.height));
        for (SelectableElement element : SelectableElement.values()) {
            Rect rect = (element != movingElement) ? getElementRect(element) : null;
            if (rect != null) {
                guides.add(rect.y());
                guides.add(rect.y() + centerOffset(rect.height()));
                guides.add(rect.bottom());
            }
        }
        return guides;
    }

    /**
     * The distance from an edge to the center of a side of the given length, in whole pixels like the layout centers elements, so centers line up exactly.
     */
    private static float centerOffset(float length) {
        return (float) (Math.round(length) / 2);
    }

    /**
     * How far the element has to move so the edge or center that is closest to a guide lies on it, or 0 if none is close enough.
     */
    private float snapOffset(float[] edges, List<Float> guides, boolean vertical) {
        float bestOffset = 0.0f;
        float bestGuide = Float.NaN;
        for (float edge : edges) {
            for (float guide : guides) {
                float offset = guide - edge;
                if (Math.abs(offset) <= SNAP_DISTANCE && (Float.isNaN(bestGuide) || Math.abs(offset) < Math.abs(bestOffset))) {
                    bestOffset = offset;
                    bestGuide = guide;
                }
            }
        }
        if (!Float.isNaN(bestGuide)) {
            this.snapGuides.add(new SnapGuide(vertical, bestGuide));
        }
        return bestOffset;
    }

    private float snapToGuide(float value, List<Float> guides, boolean vertical) {
        return value + snapOffset(new float[]{value}, guides, vertical);
    }

    /**
     * Moves the selected element by the given GUI pixels. Nudges get saved once the arrow keys rest for a moment.
     */
    private void nudgeSelectedElement(int deltaX, int deltaY) {
        SelectableElement element = this.selectedElement;
        if (element == null) {
            return;
        }
        if (this.nudgeSaveAtMillis == 0L) {
            beginGesture();
        }
        PlacementSettings settings = placementSettings(element);
        int[] offsets = currentOffsets(element);
        setPendingValue(settings.offsetX(), offsets[0] + deltaX);
        setPendingValue(settings.offsetY(), offsets[1] + deltaY);
        syncOptions();
        this.nudgeSaveAtMillis = Util.getMillis() + NUDGE_SAVE_DELAY_MILLIS;
    }

    private int[] currentOffsets(SelectableElement element) {
        return switch (element) {
            case LOGO -> new int[]{this.options.logo().offsetX(), this.options.logo().offsetY()};
            case PROGRESS_BAR -> new int[]{this.options.bar().offsetX(), this.options.bar().offsetY()};
            case LOGGER -> new int[]{this.options.logger().offsetX(), this.options.logger().offsetY()};
            case CPU_INDICATOR, MEMORY_INDICATOR -> {
                EarlyLoadingOptions.UsageIndicatorOptions indicator = this.options.usageIndicator(element.usageIndicator());
                yield new int[]{indicator.offsetX(), indicator.offsetY()};
            }
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> {
                EarlyLoadingOptions.ImageOptions watermark = this.options.watermark(element.watermarkCorner());
                yield new int[]{watermark.offsetX(), watermark.offsetY()};
            }
        };
    }

    /**
     * Previews the options that put the element at the given spot of the preview.
     *
     * @param resized If the size changed too. Moving an element keeps its size options, so an automatic size stays automatic.
     */
    private void applyElementRect(SelectableElement element, Rect rect, boolean resized) {
        EarlyLoadingLayout currentLayout = this.layout;
        if (currentLayout == null) {
            return;
        }
        Placement placement = switch (element) {
            case LOGO -> currentLayout.logoPlacement(rect);
            case PROGRESS_BAR -> currentLayout.barPlacement(rect);
            case LOGGER -> currentLayout.loggerPlacement(rect);
            case CPU_INDICATOR, MEMORY_INDICATOR -> currentLayout.usageIndicatorPlacement(rect);
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> currentLayout.watermarkPlacement(element.watermarkCorner(), rect);
        };
        PlacementSettings settings = placementSettings(element);
        if (resized && settings.width() != null && settings.height() != null) {
            setPendingValue(settings.width(), placement.width());
            setPendingValue(settings.height(), placement.height());
        }
        setPendingValue(settings.offsetX(), placement.offsetX());
        setPendingValue(settings.offsetY(), placement.offsetY());
        syncOptions();
    }

    private static PlacementSettings placementSettings(SelectableElement element) {
        return switch (element) {
            case LOGO -> PlacementSettings.of(EarlyLoadingSettings.LOGO);
            case PROGRESS_BAR -> new PlacementSettings(EarlyLoadingSettings.BAR.width(), EarlyLoadingSettings.BAR.height(), EarlyLoadingSettings.BAR.offsetX(), EarlyLoadingSettings.BAR.offsetY());
            case LOGGER -> new PlacementSettings(null, null, EarlyLoadingSettings.LOGGER.offsetX(), EarlyLoadingSettings.LOGGER.offsetY());
            case CPU_INDICATOR, MEMORY_INDICATOR -> {
                EarlyLoadingSettings.UsageIndicatorSettings indicator = EarlyLoadingSettings.usageIndicator(element.usageIndicator());
                yield new PlacementSettings(indicator.width(), indicator.height(), indicator.offsetX(), indicator.offsetY());
            }
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> PlacementSettings.of(EarlyLoadingSettings.watermark(element.watermarkCorner()));
        };
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Context menus
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    private void rebuildContextMenus() {
        for (ContextMenu menu : this.contextMenus) {
            this.removeWidget(menu);
        }
        this.contextMenus.clear();
        this.elementContextMenus.clear();
        this.backgroundContextMenu = registerContextMenu(this.menus.createBackgroundContextMenu());
        this.elementContextMenus.put(SelectableElement.LOGO, registerContextMenu(this.menus.createLogoContextMenu()));
        this.elementContextMenus.put(SelectableElement.PROGRESS_BAR, registerContextMenu(this.menus.createProgressBarContextMenu()));
        this.elementContextMenus.put(SelectableElement.LOGGER, registerContextMenu(this.menus.createLoggerContextMenu()));
        for (SelectableElement element : SelectableElement.values()) {
            if (element.watermarkCorner() != null) {
                this.elementContextMenus.put(element, registerContextMenu(this.menus.createWatermarkContextMenu(element, element.watermarkCorner())));
            } else if (element.usageIndicator() != null) {
                this.elementContextMenus.put(element, registerContextMenu(this.menus.createUsageIndicatorContextMenu(element, element.usageIndicator())));
            }
        }
    }

    private ContextMenu registerContextMenu(ContextMenu menu) {
        this.contextMenus.add(menu);
        this.addRenderableWidget(menu);
        return menu;
    }

    private boolean openContextMenuAt(double mouseX, double mouseY) {
        SelectableElement hit = hitTestElement(mouseX, mouseY);
        setSelectedElement(hit);
        return openContextMenu((hit != null) ? this.elementContextMenus.get(hit) : this.backgroundContextMenu);
    }

    private boolean openContextMenu(@Nullable ContextMenu menu) {
        if (menu == null) {
            return false;
        }
        closeAllContextMenus();
        menu.openMenuAtMouse();
        return true;
    }

    private void closeAllContextMenus() {
        for (ContextMenu menu : this.contextMenus) {
            menu.closeMenu();
        }
    }

    private boolean isAnyContextMenuHovered() {
        for (ContextMenu menu : this.contextMenus) {
            if (menu.isOpen() && (menu.isHovered() || menu.isUserNavigatingInMenu())) {
                return true;
            }
        }
        return false;
    }

    private static ResourceSupplier<ITexture> createBundledSupplier(ResourceLocation location) {
        try {
            ResourceSource source = ResourceSource.of(location.toString(), ResourceSourceType.LOCATION);
            return ResourceSupplier.image(source.getSourceWithPrefix());
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to create bundled texture supplier for {}", location, ex);
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
    }

    /**
     * The elements of the early loading screen that can get selected in the editor.
     */
    enum SelectableElement {

        LOGO(null, null, true),
        PROGRESS_BAR(null, null, true),
        WATERMARK_TOP_LEFT(WatermarkCorner.TOP_LEFT, null, true),
        WATERMARK_TOP_RIGHT(WatermarkCorner.TOP_RIGHT, null, true),
        WATERMARK_BOTTOM_LEFT(WatermarkCorner.BOTTOM_LEFT, null, true),
        WATERMARK_BOTTOM_RIGHT(WatermarkCorner.BOTTOM_RIGHT, null, true),
        MEMORY_INDICATOR(null, UsageIndicatorType.MEMORY, true),
        CPU_INDICATOR(null, UsageIndicatorType.CPU, true),
        // The logger has no size, only a position
        LOGGER(null, null, false);

        /** The reverse render order, so the element on top gets hit first. */
        private static final SelectableElement[] HIT_TEST_ORDER = {LOGGER, CPU_INDICATOR, MEMORY_INDICATOR, WATERMARK_BOTTOM_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_TOP_LEFT, PROGRESS_BAR, LOGO};

        @Nullable
        private final WatermarkCorner watermarkCorner;
        @Nullable
        private final UsageIndicatorType usageIndicator;
        private final boolean resizable;

        SelectableElement(@Nullable WatermarkCorner watermarkCorner, @Nullable UsageIndicatorType usageIndicator, boolean resizable) {
            this.watermarkCorner = watermarkCorner;
            this.usageIndicator = usageIndicator;
            this.resizable = resizable;
        }

        private WatermarkCorner watermarkCorner() {
            return this.watermarkCorner;
        }

        private UsageIndicatorType usageIndicator() {
            return this.usageIndicator;
        }

        private boolean isResizable() {
            return this.resizable;
        }

    }

    private enum ResizeHandle {

        TOP_LEFT(true, true, false, false),
        TOP_RIGHT(false, true, true, false),
        BOTTOM_LEFT(true, false, false, true),
        BOTTOM_RIGHT(false, false, true, true),
        TOP(false, true, false, false),
        BOTTOM(false, false, false, true),
        LEFT(true, false, false, false),
        RIGHT(false, false, true, false);

        private final boolean adjustsLeft;
        private final boolean adjustsTop;
        private final boolean adjustsRight;
        private final boolean adjustsBottom;

        ResizeHandle(boolean adjustsLeft, boolean adjustsTop, boolean adjustsRight, boolean adjustsBottom) {
            this.adjustsLeft = adjustsLeft;
            this.adjustsTop = adjustsTop;
            this.adjustsRight = adjustsRight;
            this.adjustsBottom = adjustsBottom;
        }

        private boolean adjustsLeft() {
            return this.adjustsLeft;
        }

        private boolean adjustsTop() {
            return this.adjustsTop;
        }

        private boolean adjustsRight() {
            return this.adjustsRight;
        }

        private boolean adjustsBottom() {
            return this.adjustsBottom;
        }

        private float x(Rect rect) {
            return this.adjustsLeft ? rect.x() : (this.adjustsRight ? rect.right() : rect.centerX());
        }

        private float y(Rect rect) {
            return this.adjustsTop ? rect.y() : (this.adjustsBottom ? rect.bottom() : rect.centerY());
        }

        private long cursor() {
            boolean horizontal = this.adjustsLeft || this.adjustsRight;
            boolean vertical = this.adjustsTop || this.adjustsBottom;
            if (horizontal && vertical) {
                return CursorHandler.CURSOR_RESIZE_ALL;
            }
            return horizontal ? CursorHandler.CURSOR_RESIZE_HORIZONTAL : CursorHandler.CURSOR_RESIZE_VERTICAL;
        }

    }

    /**
     * The options that place an element. Width and height are {@code null} for elements without size.
     */
    private record PlacementSettings(@Nullable Setting<Integer> width, @Nullable Setting<Integer> height, Setting<Integer> offsetX, Setting<Integer> offsetY) {

        private static PlacementSettings of(EarlyLoadingSettings.ImageSettings image) {
            return new PlacementSettings(image.width(), image.height(), image.offsetX(), image.offsetY());
        }

        private List<Setting<Integer>> all() {
            List<Setting<Integer>> settings = new ArrayList<>(4);
            if (this.width != null) {
                settings.add(this.width);
            }
            if (this.height != null) {
                settings.add(this.height);
            }
            settings.add(this.offsetX);
            settings.add(this.offsetY);
            return settings;
        }

    }

    private record PreviewPhase(String name, int steps) {}

    private record SnapGuide(boolean vertical, float position) {}

    private record GridPalette(int centerColor, int normalColor) {}

    private record ResizeSession(SelectableElement element, ResizeHandle handle, Rect initial) {}

    private record MoveSession(SelectableElement element, float grabOffsetX, float grabOffsetY, float width, float height) {}

    private record PendingMove(SelectableElement element, float initialMouseX, float initialMouseY, float grabOffsetX, float grabOffsetY, float width, float height) {}

    private record PreviewMessage(String text, long createdAtNanos) {}

}
