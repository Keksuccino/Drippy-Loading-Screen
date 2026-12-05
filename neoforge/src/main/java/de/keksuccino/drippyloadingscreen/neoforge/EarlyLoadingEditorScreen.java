package de.keksuccino.drippyloadingscreen.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import de.keksuccino.drippyloadingscreen.DrippyLoadingScreen;
import de.keksuccino.drippyloadingscreen.Options;
import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Placement;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingProgress;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingTextures;
import de.keksuccino.drippyloadingscreen.earlyshared.sync.EarlyWindowReferenceSizeStore;
import de.keksuccino.drippyloadingscreen.earlyshared.sync.EarlyWindowReferenceSizeStore.ReferenceSize;
import de.keksuccino.drippyloadingscreen.neoforge.EarlyLoadingEditorCanvas.EditorTexture;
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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Editor for the early loading screen. It shows a live preview of the early window, rendered by the same code as the real early window, and lets
 * the user move, resize and configure its elements.
 */
public class EarlyLoadingEditorScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Component TITLE = Component.translatable("drippyloadingscreen.screen.early_loading_preview");
    private static final ResourceLocation MOJANG_LOGO_LOCATION = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/title/mojangstudios.png");
    private static final ResourceSupplier<ITexture> MOJANG_LOGO_SUPPLIER = createBundledSupplier(MOJANG_LOGO_LOCATION);

    private static final int DEFAULT_REFERENCE_WIDTH = 854;
    private static final int DEFAULT_REFERENCE_HEIGHT = 480;
    private static final long PREVIEW_MESSAGE_INTERVAL_NANOS = 2_000_000_000L;
    private static final int PREVIEW_MAX_MESSAGES = 12;
    private static final String[] PREVIEW_MESSAGES = {
            "Initializing Drippy Early Window renderer...",
            "Connecting to loading pipeline",
            "Registering FancyMenu compatibility hooks",
            "Preparing APNG decoder",
            "Waiting for Minecraft bootstrap",
            "Completing early window handoff"
    };
    private static final int RESIZE_HANDLE_SIZE = 4;
    private static final float MIN_RESIZE_SIZE = 8.0f;
    private static final float ELEMENT_DRAG_CRUMPLE_ZONE = 5.0f;
    private static final float GRID_CONTRAST_THRESHOLD_CENTER = 1.04f;
    private static final float GRID_CONTRAST_THRESHOLD_NORMAL = 1.35f;
    private static final int PLACEHOLDER_FILL_COLOR = 0x40666666;
    private static final int PLACEHOLDER_OUTLINE_COLOR = 0x99FFFFFF;
    private static final int PLACEHOLDER_STRIPE_COLOR = 0x73FFFFFF;

    private final EarlyLoadingEditorMenus menus = new EarlyLoadingEditorMenus(this);
    private final EarlyLoadingRenderer<EditorTexture> renderer = new EarlyLoadingRenderer<>();
    private final EarlyLoadingTextures<EditorTexture> textures = new EarlyLoadingTextures<>();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();
    private final Map<String, ResourceSupplier<ITexture>> textureSuppliers = new HashMap<>();
    private final List<PreviewMessage> previewMessages = new ArrayList<>();
    private final List<LoggerMessage> loggerMessages = new ArrayList<>();
    private final List<ContextMenu> contextMenus = new ArrayList<>();
    private final EnumMap<SelectableElement, ContextMenu> elementContextMenus = new EnumMap<>(SelectableElement.class);
    private EarlyLoadingOptions options;
    @Nullable
    private EarlyLoadingEditorMenus.ColorPreview colorPreview;
    @Nullable
    private EarlyLoadingEditorCanvas canvas;
    @Nullable
    private EarlyLoadingLayout layout;
    private float guiFactor = 1.0f;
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
    private boolean referenceSizeLoaded;
    @Nullable
    private ReferenceSize storedReferenceSize;

    private long lastFrameNanos;
    private float simulationProgress;
    private float simulationStateTimer;
    private boolean simulationDeterminate = true;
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
        syncOptions();
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (this.canvas == null) {
            return;
        }
        // Other GUI rendering can leave blending disabled
        RenderSystem.enableBlend();
        long now = Util.getNanos();
        float deltaSeconds = (this.lastFrameNanos == 0L) ? 0.0f : (now - this.lastFrameNanos) / 1_000_000_000f;
        this.lastFrameNanos = now;
        updateProgressSimulation(deltaSeconds);
        updatePreviewMessages(now);
        updateTextures();

        // The preview renders in window pixels, like the early window, and scales them down to GUI units
        var window = this.minecraft.getWindow();
        float canvasWidth = Math.max(1, window.getWidth());
        float canvasHeight = Math.max(1, window.getHeight());
        this.guiFactor = 1.0f / (float) Math.max(1.0D, window.getGuiScale());
        Viewport viewport = new Viewport(canvasWidth, canvasHeight, (int) canvasWidth, (int) canvasHeight, resolveReferenceWidth(), resolveReferenceHeight());
        int backgroundColor = this.options.backgroundColor(this.minecraft.options.darkMojangStudiosBackground().get());
        EarlyLoadingRenderer.Frame<EditorTexture> frame = new EarlyLoadingRenderer.Frame<>(this.options, viewport, this.textures, backgroundColor, this.progress, this.loggerMessages, true, now);

        EarlyLoadingEditorCanvas editorCanvas = this.canvas;
        editorCanvas.begin(graphics, this.guiFactor);
        this.layout = this.renderer.render(editorCanvas, frame, () -> {
            // The grid sits between the background and the elements, and draws in GUI units
            editorCanvas.end();
            renderEditorGrid(graphics, backgroundColor);
            editorCanvas.begin(graphics, this.guiFactor);
        });
        editorCanvas.end();

        renderPlaceholders(graphics);
        renderElementHoverIndicators(graphics, mouseX, mouseY);
        updateCursorForResizeHandles(mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The preview renders its own background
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
                handleResizeDrag(mouseX, mouseY, Screen.hasShiftDown());
                return true;
            }
            ensureMoveSessionStarted(mouseX, mouseY);
            if (this.activeMove != null) {
                handleMoveDrag(mouseX, mouseY);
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
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        super.removed();
        closeAllContextMenus();
        this.renderer.close();
        this.textureSuppliers.clear();
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Preview state
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * Reads the options again, with the same parser the early window uses, so the preview shows what the early window will show.
     */
    private void syncOptions() {
        Options drippyOptions = DrippyLoadingScreen.getOptions();
        EarlyLoadingEditorMenus.ColorPreview preview = this.colorPreview;
        this.options = EarlyLoadingOptionsParser.parse(drippyOptions.getEarlyLoadingValues((preview != null) ? preview.key() : null, (preview != null) ? preview.hex() : null));
    }

    /**
     * Runs the option change and updates the preview.
     */
    void applyOptionChange(@NotNull Runnable change) {
        change.run();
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
     * The preview has no actual loading progress, so it loops through a fake one: the bar fills up for a few seconds, then shows the
     * animation of an unknown progress for a moment.
     */
    private void updateProgressSimulation(float deltaSeconds) {
        this.simulationStateTimer += deltaSeconds;
        if (this.simulationDeterminate && this.simulationStateTimer >= 8.0f) {
            this.simulationDeterminate = false;
            this.simulationStateTimer = 0.0f;
        } else if (!this.simulationDeterminate && this.simulationStateTimer >= 3.0f) {
            this.simulationDeterminate = true;
            this.simulationStateTimer = 0.0f;
            this.simulationProgress = 0.0f;
        }
        if (this.simulationDeterminate) {
            this.simulationProgress = (this.simulationProgress + deltaSeconds * 0.18f) % 1.05f;
            this.progress.update(Mth.clamp(this.simulationProgress, 0.0f, 1.0f), deltaSeconds);
        } else {
            this.progress.update(-1.0f, deltaSeconds);
        }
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
            this.textures.setLogo(fetchTexture(MOJANG_LOGO_SUPPLIER), true);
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
        return fetchTexture(this.textureSuppliers.computeIfAbsent(path, EarlyLoadingEditorMenus::createRawImageSupplier));
    }

    @Nullable
    private static EditorTexture fetchTexture(@NotNull ResourceSupplier<ITexture> supplier) {
        ITexture texture = supplier.get();
        if (texture == null || !texture.isReady()) {
            return null;
        }
        ResourceLocation location = texture.getResourceLocation();
        if (location == null) {
            return null;
        }
        return new EditorTexture(location, Math.max(1, texture.getWidth()), Math.max(1, texture.getHeight()));
    }

    private float resolveReferenceWidth() {
        if (this.options.windowWidthOverride() > 0) {
            return this.options.windowWidthOverride();
        }
        ReferenceSize stored = getStoredReferenceSize();
        if (stored != null) {
            return stored.width();
        }
        int configured = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH);
        return (configured > 0) ? configured : DEFAULT_REFERENCE_WIDTH;
    }

    private float resolveReferenceHeight() {
        if (this.options.windowHeightOverride() > 0) {
            return this.options.windowHeightOverride();
        }
        ReferenceSize stored = getStoredReferenceSize();
        if (stored != null) {
            return stored.height();
        }
        int configured = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT);
        return (configured > 0) ? configured : DEFAULT_REFERENCE_HEIGHT;
    }

    /**
     * The window size the early window used the last time it opened, so the preview scales its elements the same way.
     */
    @Nullable
    private ReferenceSize getStoredReferenceSize() {
        if (!this.referenceSizeLoaded) {
            this.referenceSizeLoaded = true;
            this.storedReferenceSize = EarlyWindowReferenceSizeStore.load(DrippyLoadingScreen.MOD_DIR.toPath()).orElse(null);
        }
        return this.storedReferenceSize;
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
                drawPlaceholderOverlay(graphics, toGui(rect));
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
        graphics.pose().translate(rect.x() + rect.width() / 2.0f, rect.y() + rect.height() / 2.0f, 0.0f);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(-45.0f));
        float span = (float) Math.hypot(rect.width(), rect.height()) + 20.0f;
        float stripeSpacing = 20.0f;
        float stripeThickness = 6.0f;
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
            Rect guiRect = toGui(rect);
            int color = selected ? selectedColor : hoverColor;
            drawEditorHoverBorder(graphics, guiRect, color);
            if (selected && element.isResizable()) {
                drawResizeHandles(graphics, guiRect, color);
            }
        }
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
        ResizeHandle handle = (rect != null) ? detectHandle(toGui(rect), mouseX, mouseY) : null;
        if (handle != null) {
            CursorHandler.setClientTickCursor(handle.cursor());
        }
    }

    // ---------------------------------------------------------------------------------------------------------------------------------------------
    // Selecting, moving and resizing elements
    // ---------------------------------------------------------------------------------------------------------------------------------------------

    /**
     * Where the element is in the preview, in window pixels, or {@code null} if it isn't in the preview right now.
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
        double canvasX = mouseX / this.guiFactor;
        double canvasY = mouseY / this.guiFactor;
        Rect rect = getElementRect(element);
        Rect textRect = getElementTextRect(element);
        return (rect != null && rect.contains(canvasX, canvasY)) || (textRect != null && textRect.contains(canvasX, canvasY));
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
        this.selectedElement = element;
        this.activeResize = null;
        this.activeMove = null;
        this.pendingMove = null;
    }

    private boolean tryBeginResize(double mouseX, double mouseY) {
        if (this.selectedElement == null || !this.selectedElement.isResizable()) {
            return false;
        }
        Rect rect = getElementRect(this.selectedElement);
        if (rect == null) {
            return false;
        }
        ResizeHandle handle = detectHandle(toGui(rect), mouseX, mouseY);
        if (handle == null) {
            return false;
        }
        this.activeMove = null;
        this.pendingMove = null;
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
        float canvasX = (float) (mouseX / this.guiFactor);
        float canvasY = (float) (mouseY / this.guiFactor);
        this.pendingMove = new PendingMove(element, canvasX, canvasY, canvasX - rect.x(), canvasY - rect.y(), rect.width(), rect.height());
    }

    /**
     * Moving only starts once the mouse got dragged a bit, so clicking an element to select it doesn't move it by accident.
     */
    private void ensureMoveSessionStarted(double mouseX, double mouseY) {
        PendingMove pending = this.pendingMove;
        if (pending == null) {
            return;
        }
        float canvasX = (float) (mouseX / this.guiFactor);
        float canvasY = (float) (mouseY / this.guiFactor);
        if (Math.abs(canvasX - pending.initialMouseX()) < ELEMENT_DRAG_CRUMPLE_ZONE && Math.abs(canvasY - pending.initialMouseY()) < ELEMENT_DRAG_CRUMPLE_ZONE) {
            return;
        }
        this.activeMove = new MoveSession(pending.element(), pending.grabOffsetX(), pending.grabOffsetY(), pending.width(), pending.height());
        this.pendingMove = null;
    }

    @Nullable
    private static ResizeHandle detectHandle(Rect guiRect, double mouseX, double mouseY) {
        int half = RESIZE_HANDLE_SIZE / 2;
        for (ResizeHandle handle : ResizeHandle.values()) {
            if (Math.abs(mouseX - handle.x(guiRect)) <= half && Math.abs(mouseY - handle.y(guiRect)) <= half) {
                return handle;
            }
        }
        return null;
    }

    private void handleResizeDrag(double mouseX, double mouseY, boolean keepAspectRatio) {
        ResizeSession session = this.activeResize;
        if (session == null || this.layout == null) {
            return;
        }
        float canvasX = Mth.clamp((float) (mouseX / this.guiFactor), 0.0f, this.layout.width());
        float canvasY = Mth.clamp((float) (mouseY / this.guiFactor), 0.0f, this.layout.height());
        Rect initial = session.initial();
        float left = initial.x();
        float top = initial.y();
        float right = initial.right();
        float bottom = initial.bottom();
        if (session.handle().adjustsLeft()) {
            left = Math.min(canvasX, initial.right() - MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsRight()) {
            right = Math.max(canvasX, left + MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsTop()) {
            top = Math.min(canvasY, initial.bottom() - MIN_RESIZE_SIZE);
        }
        if (session.handle().adjustsBottom()) {
            bottom = Math.max(canvasY, top + MIN_RESIZE_SIZE);
        }
        Rect resized = new Rect(left, top, right - left, bottom - top);
        if (keepAspectRatio) {
            resized = lockAspectRatio(resized, session);
        }
        applyElementRect(session.element(), resized);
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

    private void handleMoveDrag(double mouseX, double mouseY) {
        MoveSession session = this.activeMove;
        if (session == null || this.layout == null) {
            return;
        }
        float left = Mth.clamp((float) (mouseX / this.guiFactor) - session.grabOffsetX(), 0.0f, Math.max(0.0f, this.layout.width() - session.width()));
        float top = Mth.clamp((float) (mouseY / this.guiFactor) - session.grabOffsetY(), 0.0f, Math.max(0.0f, this.layout.height() - session.height()));
        applyElementRect(session.element(), new Rect(left, top, session.width(), session.height()));
    }

    /**
     * Saves the options that put the element at the given spot of the preview.
     */
    private void applyElementRect(SelectableElement element, Rect rect) {
        EarlyLoadingLayout currentLayout = this.layout;
        if (currentLayout == null) {
            return;
        }
        Options options = DrippyLoadingScreen.getOptions();
        switch (element) {
            case LOGO -> {
                Options.EarlyImageOptions logo = options.earlyLoadingLogo;
                applyPlacement(currentLayout.logoPlacement(rect), logo.width(), logo.height(), logo.offsetX(), logo.offsetY());
            }
            case PROGRESS_BAR -> {
                Options.EarlyBarOptions bar = options.earlyLoadingBar;
                applyPlacement(currentLayout.barPlacement(rect), bar.width(), bar.height(), bar.offsetX(), bar.offsetY());
            }
            case LOGGER -> {
                Options.EarlyLoggerOptions logger = options.earlyLoadingLogger;
                applyPlacement(currentLayout.loggerPlacement(rect), null, null, logger.offsetX(), logger.offsetY());
            }
            case CPU_INDICATOR, MEMORY_INDICATOR -> {
                Options.EarlyUsageIndicatorOptions indicator = options.earlyLoadingUsageIndicator(element.usageIndicator());
                applyPlacement(currentLayout.usageIndicatorPlacement(rect), indicator.width(), indicator.height(), indicator.offsetX(), indicator.offsetY());
            }
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> {
                Options.EarlyImageOptions watermark = options.earlyLoadingWatermark(element.watermarkCorner());
                applyPlacement(currentLayout.watermarkPlacement(element.watermarkCorner(), rect), watermark.width(), watermark.height(), watermark.offsetX(), watermark.offsetY());
            }
        }
    }

    private void applyPlacement(Placement placement, @Nullable Options.Option<Integer> width, @Nullable Options.Option<Integer> height, Options.Option<Integer> offsetX, Options.Option<Integer> offsetY) {
        applyOptionChange(() -> {
            if (width != null) {
                width.setValue(placement.width());
            }
            if (height != null) {
                height.setValue(placement.height());
            }
            offsetX.setValue(placement.offsetX());
            offsetY.setValue(placement.offsetY());
        });
    }

    private Rect toGui(Rect canvasRect) {
        return new Rect(canvasRect.x() * this.guiFactor, canvasRect.y() * this.guiFactor, canvasRect.width() * this.guiFactor, canvasRect.height() * this.guiFactor);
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
                this.elementContextMenus.put(element, registerContextMenu(this.menus.createWatermarkContextMenu(element.watermarkCorner())));
            } else if (element.usageIndicator() != null) {
                this.elementContextMenus.put(element, registerContextMenu(this.menus.createUsageIndicatorContextMenu(element.usageIndicator())));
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
    private enum SelectableElement {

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
            return this.adjustsLeft ? rect.x() : (this.adjustsRight ? rect.right() : rect.x() + rect.width() / 2.0f);
        }

        private float y(Rect rect) {
            return this.adjustsTop ? rect.y() : (this.adjustsBottom ? rect.bottom() : rect.y() + rect.height() / 2.0f);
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

    private record GridPalette(int centerColor, int normalColor) {}

    private record ResizeSession(SelectableElement element, ResizeHandle handle, Rect initial) {}

    private record MoveSession(SelectableElement element, float grabOffsetX, float grabOffsetY, float width, float height) {}

    private record PendingMove(SelectableElement element, float initialMouseX, float initialMouseY, float grabOffsetX, float grabOffsetY, float width, float height) {}

    private record PreviewMessage(String text, long createdAtNanos) {}


}
