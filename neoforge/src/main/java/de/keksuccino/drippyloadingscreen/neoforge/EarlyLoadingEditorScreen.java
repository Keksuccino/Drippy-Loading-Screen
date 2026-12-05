package de.keksuccino.drippyloadingscreen.neoforge;

import de.keksuccino.drippyloadingscreen.DrippyLoadingScreen;
import de.keksuccino.drippyloadingscreen.DrippyUtils;
import de.keksuccino.drippyloadingscreen.Options;
import de.keksuccino.drippyloadingscreen.earlyloading.EarlyLoadingUsageIndicator;
import de.keksuccino.drippyloadingscreen.earlyloading.SystemUsageSampler;
import de.keksuccino.drippyloadingscreen.earlyloading.SystemUsageSampler.UsageSnapshot;
import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.util.cycle.CommonCycles;
import de.keksuccino.fancymenu.util.file.FileFilter;
import de.keksuccino.fancymenu.util.file.type.FileMediaType;
import de.keksuccino.fancymenu.util.file.type.groups.FileTypeGroup;
import de.keksuccino.fancymenu.util.file.type.types.FileTypes;
import de.keksuccino.fancymenu.util.file.type.types.ImageFileType;
import de.keksuccino.fancymenu.util.input.TextValidators;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuUtils;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.Dialogs;
import de.keksuccino.fancymenu.util.rendering.ui.icon.MaterialIcons;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindow;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ColorPickerWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.screen.TextInputWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.screen.resource.ResourceChooserWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.cursor.CursorHandler;
import de.keksuccino.fancymenu.util.rendering.ui.tooltip.UITooltip;
import de.keksuccino.fancymenu.util.resource.ResourceSource;
import de.keksuccino.fancymenu.util.resource.ResourceSourceType;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.neoforged.fml.loading.FMLConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;

public class EarlyLoadingEditorScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Component TITLE = Component.translatable("drippyloadingscreen.screen.early_loading_preview");
    private static final Identifier MOJANG_LOGO_LOCATION = Identifier.fromNamespaceAndPath("minecraft", "textures/gui/title/mojangstudios.png");
    private static final ResourceSupplier<ITexture> MOJANG_LOGO_SUPPLIER = createBundledSupplier(MOJANG_LOGO_LOCATION);
    private static final float MOJANG_LOGO_U_OVERLAP = 0.0625f;

    private static final String[] PLACEHOLDER_TEXTURE_VALUES = {
            "/config/fancymenu/assets/some_image.png",
            "/config/fancymenu/assets/some_bar_background_image.png",
            "/config/fancymenu/assets/some_bar_progress_image.png"
    };
    private static final FileFilter PNG_APNG_FILE_FILTER = file -> {
        if (file.isDirectory()) {
            return true;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".apng");
    };
    private static final FileTypeGroup<ImageFileType> PNG_APNG_FILE_TYPES = FileTypeGroup.of(FileTypes.PNG_IMAGE, FileTypes.APNG_IMAGE);
    private static final String REFERENCE_SIZE_FILE = "early_window_reference.properties";

    private static final int DEFAULT_REFERENCE_WIDTH = 854;
    private static final int DEFAULT_REFERENCE_HEIGHT = 480;

    private static final float INDETERMINATE_SEGMENT_WIDTH = 0.3f;
    private static final float LOGGER_BASE_TEXT_SCALE = 1.35f;
    private static final float LOGGER_LINE_HEIGHT = 12.0f;
    private static final float LOGGER_MARGIN = 10.0f;
    private static final float LOGGER_MIN_UI_SCALE = 0.75f;
    private static final int WATERMARK_PLACEHOLDER_SIZE = 128;
    private static final int LOGGER_MAX_VISIBLE_LINES = 6;
    private static final int LOGGER_MAX_MESSAGE_LENGTH = 256;
    private static final long LOGGER_DEBUG_MESSAGE_INTERVAL_NANOS = 2_000_000_000L;
    private static final String[] LOGGER_DEBUG_MESSAGE_POOL = {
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
    // Usage indicator layout, mirrored from EarlyWindowUsageIndicatorRenderer of the early window module
    private static final float USAGE_INDICATOR_TEXT_BASE_SCALE = 1.35f;
    private static final float USAGE_INDICATOR_TEXT_MIN_UI_SCALE = 0.75f;
    private static final float USAGE_INDICATOR_TEXT_SPACING = 3.0f;
    private static final float USAGE_INDICATOR_FILL_SMOOTHING_SPEED = 6.0f;
    private static final double USAGE_INDICATOR_TEXT_SCALE_STEP = 0.05D;

    private EarlyLoadingVisualOptions visualOptions;
    private TextureSuppliers textureSuppliers;
    private ColorScheme colorScheme;
    private boolean referenceSizeLoaded;
    @Nullable
    private StoredReferenceSize cachedReferenceSize;

    private ContextMenu backgroundContextMenu;
    private ContextMenu logoContextMenu;
    private ContextMenu progressBarContextMenu;
    private final EnumMap<WatermarkAnchor, ContextMenu> watermarkContextMenus = new EnumMap<>(WatermarkAnchor.class);
    private final EnumMap<WatermarkAnchor, ElementBounds> watermarkBounds = new EnumMap<>(WatermarkAnchor.class);
    private final EnumMap<SelectableElement, ElementGeometry> elementGeometries = new EnumMap<>(SelectableElement.class);
    private final EnumMap<EarlyLoadingUsageIndicator, ContextMenu> usageIndicatorContextMenus = new EnumMap<>(EarlyLoadingUsageIndicator.class);
    private final EnumMap<EarlyLoadingUsageIndicator, ElementBounds> usageIndicatorBounds = new EnumMap<>(EarlyLoadingUsageIndicator.class);
    // The text below an indicator's bar is clickable too, because the bar alone can be very thin
    private final EnumMap<EarlyLoadingUsageIndicator, ElementBounds> usageIndicatorTextBounds = new EnumMap<>(EarlyLoadingUsageIndicator.class);
    private final float[] displayedIndicatorUsages = new float[EarlyLoadingUsageIndicator.values().length];
    private final IndicatorText[] indicatorTexts = new IndicatorText[EarlyLoadingUsageIndicator.values().length];
    @Nullable
    private SystemUsageSampler usageSampler;
    @Nullable
    private EarlyLoadingUsageIndicator.ColorPreview colorPreview;
    private long lastUsageIndicatorFrameNanos;
    private final List<ContextMenu> contextMenus = new ArrayList<>();
    private ElementBounds backgroundBounds;
    private ElementBounds logoBounds;
    private ElementBounds progressBarBounds;
    @Nullable
    private SelectableElement selectedElement;
    @Nullable
    private ResizeSession activeResize;
    @Nullable
    private MoveSession activeMove;
    @Nullable
    private PendingMove pendingMove;
    @Nullable
    private RenderMetrics lastRenderMetrics;
    private float lastUiScale = 1.0f;
    private float lastProgressDefaultY;

    private float baseWidth;
    private float baseHeight;

    private float displayedProgress;
    private float simulationProgress;
    private float simulationStateTimer;
    private boolean simulationDeterminate = true;
    private boolean progressIndeterminate;
    private float indeterminateOffset;
    private long lastProgressSampleNanos;

    private final List<DebugLoggerMessage> loggerMessages = new ArrayList<>();
    private long lastLoggerMessageNanos;

    private GridPalette cachedGridPalette;
    private int cachedGridBaseCenterColor = Integer.MIN_VALUE;
    private int cachedGridBaseNormalColor = Integer.MIN_VALUE;
    private int cachedGridBackgroundColor = Integer.MIN_VALUE;
    private boolean cachedGridBackgroundHasTexture;
    private boolean lastBackgroundTextureValid;

    public EarlyLoadingEditorScreen() {
        super(TITLE);
        this.visualOptions = EarlyLoadingVisualOptions.from(DrippyLoadingScreen.getOptions(), null);
        this.textureSuppliers = new TextureSuppliers(this.visualOptions);
        this.colorScheme = resolveColorScheme();
        this.baseWidth = resolveReferenceWidth();
        this.baseHeight = resolveReferenceHeight();
    }

    @Override
    protected void init() {
        super.init();
        syncVisualOptionsFromConfig();
        this.baseWidth = resolveReferenceWidth();
        this.baseHeight = resolveReferenceHeight();
        rebuildContextMenus();
    }

    @Override
    public void tick() {
        super.tick();
        syncVisualOptionsFromConfig();
        this.colorScheme = resolveColorScheme();
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.backgroundBounds = new ElementBounds(0.0f, 0.0f, this.width, this.height);
        this.logoBounds = null;
        this.progressBarBounds = null;
        this.watermarkBounds.clear();
        this.usageIndicatorBounds.clear();
        this.usageIndicatorTextBounds.clear();
        this.elementGeometries.clear();
        updateProgressMetrics();
        RenderMetrics metrics = captureRenderMetrics();
        this.lastRenderMetrics = metrics;
        renderBackgroundLayer(graphics, metrics);
        renderEditorGrid(graphics);
        float uiScale = computeUiScale(metrics);
        this.lastUiScale = Math.max(0.001f, uiScale);
        float logoBottom = renderLogoLayer(graphics, metrics, uiScale);
        renderProgressBar(graphics, metrics, logoBottom, uiScale);
        renderWatermarks(graphics, metrics, uiScale);
        renderUsageIndicators(graphics, metrics, uiScale);
        renderLoggerOverlay(graphics, metrics, uiScale);
        renderElementHoverIndicators(graphics, mouseX, mouseY);
        updateCursorForResizeHandles(mouseX, mouseY);
        if (this.selectedElement != null && !this.elementGeometries.containsKey(this.selectedElement)) {
            setSelectedElement(null);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Background is fully controlled by render().
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean isDoubleClick) {
        int button = event.button();
        double mouseX = event.x();
        double mouseY = event.y();
        if (super.mouseClicked(event, isDoubleClick)) {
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
            if (this.selectedElement != null) {
                setSelectedElement(null);
            }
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
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int button = event.button();
        double mouseX = event.x();
        double mouseY = event.y();
        if (button == 0) {
            if (this.activeResize != null) {
                handleResizeDrag(mouseX, mouseY, event);
                return true;
            }
            ensureMoveSessionStarted(mouseX, mouseY);
            if (this.activeMove != null) {
                handleMoveDrag(mouseX, mouseY, event);
                return true;
            }
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int button = event.button();
        if (button == 0) {
            boolean handled = false;
            if (this.activeResize != null) {
                this.activeResize = null;
                handled = true;
            }
            if (this.activeMove != null) {
                this.activeMove = null;
                handled = true;
            }
            if (this.pendingMove != null) {
                this.pendingMove = null;
                handled = true;
            }
            if (handled) {
                return true;
            }
        }
        return super.mouseReleased(event);
    }

    @Override
    public void removed() {
        super.removed();
        closeAllContextMenus();
        if (this.usageSampler != null) {
            this.usageSampler.close();
            this.usageSampler = null;
        }
    }

    private void renderBackgroundLayer(GuiGraphicsExtractor graphics, RenderMetrics metrics) {
        graphics.fill(0, 0, this.width, this.height, toArgb(this.colorScheme.background(), 1.0f));
        TextureInfo background = fetchTexture(this.textureSuppliers.background());
        this.lastBackgroundTextureValid = background.isValid();
        if (!background.isValid()) {
            return;
        }
        float drawWidth = metrics.absoluteWidth();
        float drawHeight = metrics.absoluteHeight();
        float x = 0.0f;
        float y = 0.0f;
        if (this.visualOptions.backgroundPreserveAspectRatio() && background.width() > 0 && background.height() > 0) {
            float textureRatio = (float) background.width() / (float) background.height();
            float windowRatio = metrics.absoluteWidth() / metrics.absoluteHeight();
            if (windowRatio > textureRatio) {
                drawWidth = metrics.absoluteWidth();
                drawHeight = drawWidth / textureRatio;
                y = (metrics.absoluteHeight() - drawHeight) / 2.0f;
            } else {
                drawHeight = metrics.absoluteHeight();
                drawWidth = drawHeight * textureRatio;
                x = (metrics.absoluteWidth() - drawWidth) / 2.0f;
            }
        }
        drawTexture(graphics, background, metrics.toGui(x), metrics.toGui(y), metrics.toGui(drawWidth), metrics.toGui(drawHeight));
    }

    private void renderEditorGrid(GuiGraphicsExtractor graphics) {
        if (!FancyMenu.getOptions().showLayoutEditorGrid.getValue()) {
            return;
        }
        GridPalette gridPalette = getOrUpdateGridPalette();
        int centerColor = gridPalette.centerColor();
        int normalColor = gridPalette.normalColor();

        float scale = UIBase.calculateFixedRenderScale(1.0f);
        int scaledWidth = (int) ((float) this.width / scale);
        int scaledHeight = (int) ((float) this.height / scale);

        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);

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

        graphics.pose().popMatrix();
    }

    private GridPalette getOrUpdateGridPalette() {
        int baseCenter = UIBase.getUITheme().layout_editor_grid_color_center.getColorInt();
        int baseNormal = UIBase.getUITheme().layout_editor_grid_color_normal.getColorInt();
        int background = toArgb(this.colorScheme.background(), 1.0f);
        boolean hasTexture = this.lastBackgroundTextureValid;
        if ((this.cachedGridPalette == null)
                || (baseCenter != this.cachedGridBaseCenterColor)
                || (baseNormal != this.cachedGridBaseNormalColor)
                || (background != this.cachedGridBackgroundColor)
                || (hasTexture != this.cachedGridBackgroundHasTexture)) {
            this.cachedGridPalette = buildGridPalette(baseCenter, baseNormal, background, hasTexture);
            this.cachedGridBaseCenterColor = baseCenter;
            this.cachedGridBaseNormalColor = baseNormal;
            this.cachedGridBackgroundColor = background;
            this.cachedGridBackgroundHasTexture = hasTexture;
        }
        return this.cachedGridPalette;
    }

    private static GridPalette buildGridPalette(int centerColor, int normalColor, int backgroundColor, boolean hasTexture) {
        if (hasTexture) {
            return new GridPalette(centerColor, normalColor);
        }
        int adjustedCenter = adjustGridColorForContrast(centerColor, backgroundColor, GRID_CONTRAST_THRESHOLD_CENTER);
        int adjustedNormal = adjustGridColorForContrast(normalColor, backgroundColor, GRID_CONTRAST_THRESHOLD_NORMAL);
        return new GridPalette(adjustedCenter, adjustedNormal);
    }

    private static int adjustGridColorForContrast(int gridColor, int backgroundColor, float threshold) {
        return isGridContrastTooLow(backgroundColor, gridColor, threshold)
                ? invertGridColor(gridColor)
                : gridColor;
    }

    private static boolean isGridContrastTooLow(int backgroundColor, int gridColor, float threshold) {
        float contrast = blendedContrastRatio(backgroundColor, gridColor);
        return contrast < threshold;
    }

    private static float blendedContrastRatio(int backgroundColor, int gridColor) {
        float backgroundLuminance = computeLuminance(backgroundColor);
        float gridLuminance = computeBlendedLuminance(backgroundColor, gridColor);
        float lighter = Math.max(backgroundLuminance, gridLuminance);
        float darker = Math.min(backgroundLuminance, gridLuminance);
        return (lighter + 0.05f) / (darker + 0.05f);
    }

    private static float computeLuminance(int color) {
        float r = ARGB.red(color) / 255.0f;
        float g = ARGB.green(color) / 255.0f;
        float b = ARGB.blue(color) / 255.0f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static float computeBlendedLuminance(int backgroundColor, int gridColor) {
        float alpha = ARGB.alpha(gridColor) / 255.0f;
        float bgR = ARGB.red(backgroundColor) / 255.0f;
        float bgG = ARGB.green(backgroundColor) / 255.0f;
        float bgB = ARGB.blue(backgroundColor) / 255.0f;
        float fgR = ARGB.red(gridColor) / 255.0f;
        float fgG = ARGB.green(gridColor) / 255.0f;
        float fgB = ARGB.blue(gridColor) / 255.0f;
        float blendedR = blendChannel(bgR, fgR, alpha);
        float blendedG = blendChannel(bgG, fgG, alpha);
        float blendedB = blendChannel(bgB, fgB, alpha);
        return 0.2126f * blendedR + 0.7152f * blendedG + 0.0722f * blendedB;
    }

    private static float blendChannel(float background, float grid, float alpha) {
        return background + ((grid - background) * alpha);
    }

    private static int invertGridColor(int color) {
        int alpha = ARGB.alpha(color);
        int invertedR = 255 - ARGB.red(color);
        int invertedG = 255 - ARGB.green(color);
        int invertedB = 255 - ARGB.blue(color);
        return ARGB.color(alpha, invertedR, invertedG, invertedB);
    }

    private float renderLogoLayer(GuiGraphicsExtractor graphics, RenderMetrics metrics, float uiScale) {
        LogoTexture logo = resolveLogoTexture();
        TextureInfo logoTexture = logo.texture();
        float scaledOffsetY = this.visualOptions.logoOffsetY() * uiScale;
        int textureWidth = logoTexture.isValid() ? logoTexture.width() : 0;
        int textureHeight = logoTexture.isValid() ? logoTexture.height() : 0;
        float baseWidth = this.visualOptions.logoWidth() > 0 ? this.visualOptions.logoWidth() : textureWidth;
        float baseHeight = this.visualOptions.logoHeight() > 0 ? this.visualOptions.logoHeight() : textureHeight;
        float width = Math.max(1.0f, baseWidth * uiScale);
        float height = Math.max(1.0f, baseHeight * uiScale);
        float offsetX = this.visualOptions.logoOffsetX() * uiScale;
        float x = (metrics.absoluteWidth() - width) / 2.0f + offsetX;
        float baseline = metrics.absoluteHeight() * 0.35f;
        float y = baseline + scaledOffsetY;
        float guiX = metrics.toGui(x);
        float guiY = metrics.toGui(y);
        float guiWidth = metrics.toGui(width);
        float guiHeight = metrics.toGui(height);
        this.logoBounds = new ElementBounds(guiX, guiY, guiWidth, guiHeight);
        registerElementGeometry(SelectableElement.LOGO, this.logoBounds, x, y, width, height);
        if (this.visualOptions.hideLogo()) {
            drawPlaceholderOverlay(graphics, guiX, guiY, guiWidth, guiHeight);
            return y + height;
        }
        if (!logoTexture.isValid()) {
            return y + height;
        }
        if (logo.useBundledLayout()) {
            drawBundledMojangLogo(graphics, logoTexture, guiX, guiY, guiWidth, guiHeight);
        } else {
            drawTexture(graphics, logoTexture, guiX, guiY, guiWidth, guiHeight);
        }
        return y + height;
    }

    private void renderProgressBar(GuiGraphicsExtractor graphics, RenderMetrics metrics, float logoBottom, float uiScale) {
        float screenWidth = metrics.absoluteWidth();
        float screenHeight = metrics.absoluteHeight();
        int configuredWidth = Math.max(32, this.visualOptions.barWidth());
        int configuredHeight = Math.max(6, this.visualOptions.barHeight());
        float targetWidth = configuredWidth * uiScale;
        float targetHeight = configuredHeight * uiScale;
        float minWidth = 32.0f * uiScale;
        float minHeight = 6.0f * uiScale;
        float maxWidth = Math.max(minWidth, screenWidth - 40.0f);
        float maxHeight = Math.max(minHeight, screenHeight / 6.0f);
        float width = Mth.clamp(targetWidth, minWidth, maxWidth);
        float height = Mth.clamp(targetHeight, minHeight, maxHeight);
        float offsetX = this.visualOptions.barOffsetX() * uiScale;
        float offsetY = this.visualOptions.barOffsetY() * uiScale;
        float baseX = (screenWidth - width) / 2.0f + offsetX;
        float spacing = 32.0f * uiScale;
        float fallbackSpacing = 20.0f * uiScale;
        float defaultY = (logoBottom > 0.0f ? logoBottom + spacing : screenHeight / 2.0f + fallbackSpacing);
        this.lastProgressDefaultY = defaultY;
        float minY = 10.0f * uiScale;
        float maxY = Math.max(minY, screenHeight - height - minY);
        float baseY = Mth.clamp(defaultY + offsetY, minY, maxY);
        float minX = 10.0f * uiScale;
        float maxX = Math.max(minX, screenWidth - width - minX);
        baseX = Mth.clamp(baseX, minX, maxX);

        float guiBaseX = metrics.toGui(baseX);
        float guiBaseY = metrics.toGui(baseY);
        float guiWidth = metrics.toGui(width);
        float guiHeight = metrics.toGui(height);
        this.progressBarBounds = new ElementBounds(guiBaseX, guiBaseY, guiWidth, guiHeight);
        registerElementGeometry(SelectableElement.PROGRESS_BAR, this.progressBarBounds, baseX, baseY, width, height);
        if (this.visualOptions.hideBar()) {
            drawPlaceholderOverlay(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight);
            return;
        }
        TextureInfo barBackground = fetchTexture(this.textureSuppliers.barBackground());
        TextureInfo barProgress = fetchTexture(this.textureSuppliers.barProgress());
        boolean vanillaBar = !barBackground.isValid() && !barProgress.isValid();
        ProgressFrameMetrics frameMetrics = vanillaBar ? computeProgressFrameMetrics(guiWidth, guiHeight) : null;
        if (barBackground.isValid()) {
            drawTexture(graphics, barBackground, guiBaseX, guiBaseY, guiWidth, guiHeight);
        } else if (vanillaBar && frameMetrics != null) {
            drawVanillaProgressFrame(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight, frameMetrics);
        } else {
            drawSolidRect(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight, this.colorScheme.background().withBrightness(0.5f), 0.9f);
            drawOutline(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight, this.colorScheme.foreground(), 1.0f);
        }

        if (this.progressIndeterminate) {
            drawIndeterminateProgress(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight, frameMetrics, barProgress);
        } else {
            float clamped = Mth.clamp(this.displayedProgress, 0.0f, 1.0f);
            drawProgressSegment(graphics, guiBaseX, guiBaseY, guiWidth, guiHeight, 0.0f, clamped, frameMetrics, barProgress);
        }
    }

    private void renderWatermarks(GuiGraphicsExtractor graphics, RenderMetrics metrics, float uiScale) {
        renderWatermark(graphics, metrics, this.textureSuppliers.topLeft(), this.visualOptions.topLeftWidth(), this.visualOptions.topLeftHeight(),
                this.visualOptions.topLeftOffsetX(), this.visualOptions.topLeftOffsetY(), WatermarkAnchor.TOP_LEFT, uiScale);
        renderWatermark(graphics, metrics, this.textureSuppliers.topRight(), this.visualOptions.topRightWidth(), this.visualOptions.topRightHeight(),
                this.visualOptions.topRightOffsetX(), this.visualOptions.topRightOffsetY(), WatermarkAnchor.TOP_RIGHT, uiScale);
        renderWatermark(graphics, metrics, this.textureSuppliers.bottomLeft(), this.visualOptions.bottomLeftWidth(), this.visualOptions.bottomLeftHeight(),
                this.visualOptions.bottomLeftOffsetX(), this.visualOptions.bottomLeftOffsetY(), WatermarkAnchor.BOTTOM_LEFT, uiScale);
        renderWatermark(graphics, metrics, this.textureSuppliers.bottomRight(), this.visualOptions.bottomRightWidth(), this.visualOptions.bottomRightHeight(),
                this.visualOptions.bottomRightOffsetX(), this.visualOptions.bottomRightOffsetY(), WatermarkAnchor.BOTTOM_RIGHT, uiScale);
    }

    /**
     * Renders the CPU and memory usage indicators with the real usage of the game, so the preview looks like the real early window.
     * Hidden indicators still get rendered, but with the placeholder overlay on top, so they stay editable.
     */
    private void renderUsageIndicators(GuiGraphicsExtractor graphics, RenderMetrics metrics, float uiScale) {
        long now = Util.getNanos();
        float deltaSeconds = this.lastUsageIndicatorFrameNanos == 0L ? 0.0f : Math.max(0.0f, (now - this.lastUsageIndicatorFrameNanos) / 1_000_000_000f);
        this.lastUsageIndicatorFrameNanos = now;
        if (this.usageSampler == null) {
            this.usageSampler = new SystemUsageSampler();
        }
        UsageSnapshot snapshot = this.usageSampler.sample(now);
        for (EarlyLoadingUsageIndicator indicator : EarlyLoadingUsageIndicator.values()) {
            renderUsageIndicator(graphics, metrics, indicator, snapshot, uiScale, deltaSeconds);
        }
    }

    private void renderUsageIndicator(GuiGraphicsExtractor graphics, RenderMetrics metrics, EarlyLoadingUsageIndicator indicator, UsageSnapshot snapshot, float uiScale, float deltaSeconds) {
        EarlyLoadingUsageIndicator.Settings settings = this.visualOptions.usageIndicator(indicator);
        float width = Math.max(1.0f, settings.width() * uiScale);
        float height = Math.max(1.0f, settings.height() * uiScale);
        float x = (metrics.absoluteWidth() - width) / 2.0f + settings.offsetX() * uiScale;
        float y = settings.offsetY() * uiScale;
        float guiX = metrics.toGui(x);
        float guiY = metrics.toGui(y);
        float guiWidth = metrics.toGui(width);
        float guiHeight = metrics.toGui(height);
        ElementBounds bounds = new ElementBounds(guiX, guiY, guiWidth, guiHeight);
        this.usageIndicatorBounds.put(indicator, bounds);
        registerElementGeometry(SelectableElement.fromUsageIndicator(indicator), bounds, x, y, width, height);

        int index = indicator.ordinal();
        float targetUsage = Math.max(0.0f, indicator.usage(snapshot));
        this.displayedIndicatorUsages[index] += (targetUsage - this.displayedIndicatorUsages[index]) * Math.min(1.0f, deltaSeconds * USAGE_INDICATOR_FILL_SMOOTHING_SPEED);
        float usage = Mth.clamp(this.displayedIndicatorUsages[index], 0.0f, 1.0f);

        TextureInfo background = fetchTexture(this.textureSuppliers.usageIndicatorBackground(indicator));
        TextureInfo fill = fetchTexture(this.textureSuppliers.usageIndicatorFill(indicator));
        if (background.isValid()) {
            drawTexture(graphics, background, guiX, guiY, guiWidth, guiHeight);
            drawUsageIndicatorFill(graphics, settings, fill, guiX, guiY, guiWidth, guiHeight, usage);
        } else {
            // Without a background texture, the bar gets a Vanilla-like frame and the fill sits inside of it
            float border = Math.min(Math.max(1.0f, uiScale), Math.min(width, height) / 2.0f);
            float inset = metrics.toGui(Math.min(border * 2.0f, Math.max(0.0f, (Math.min(width, height) - 1.0f) / 2.0f)));
            drawUsageIndicatorFrame(graphics, guiX, guiY, guiWidth, guiHeight, metrics.toGui(border), settings.frameColor());
            drawUsageIndicatorFill(graphics, settings, fill, guiX + inset, guiY + inset, guiWidth - inset * 2.0f, guiHeight - inset * 2.0f, usage);
        }

        renderUsageIndicatorText(graphics, metrics, indicator, settings, snapshot, x + width / 2.0f, y + height + USAGE_INDICATOR_TEXT_SPACING * uiScale, uiScale);
        if (settings.hidden()) {
            drawPlaceholderOverlay(graphics, guiX, guiY, guiWidth, guiHeight);
        }
    }

    private void drawUsageIndicatorFrame(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float border, int argb) {
        float innerWidth = Math.max(0.0f, width - border * 2.0f);
        drawSolidRect(graphics, x, y, border, height, argb);
        drawSolidRect(graphics, x + width - border, y, border, height, argb);
        drawSolidRect(graphics, x + border, y, innerWidth, border, argb);
        drawSolidRect(graphics, x + border, y + height - border, innerWidth, border, argb);
    }

    private void drawUsageIndicatorFill(GuiGraphicsExtractor graphics, EarlyLoadingUsageIndicator.Settings settings, TextureInfo fillTexture, float x, float y, float width, float height, float usage) {
        if (usage <= 0.0f || width <= 0.0f || height <= 0.0f) {
            return;
        }
        if (fillTexture.isValid()) {
            drawProgressTextureClipped(graphics, fillTexture, x, y, width, height, 0.0f, usage);
            return;
        }
        drawSolidRect(graphics, x, y, width * usage, height, settings.fillColor(usage));
    }

    private void renderUsageIndicatorText(GuiGraphicsExtractor graphics, RenderMetrics metrics, EarlyLoadingUsageIndicator indicator, EarlyLoadingUsageIndicator.Settings settings,
                                          UsageSnapshot snapshot, float centerX, float top, float uiScale) {
        // No text until the first sample is done, like in the early window
        if (this.font == null || snapshot == UsageSnapshot.UNKNOWN) {
            return;
        }
        // The text only changes when a new sample arrives or the template gets edited, so it gets cached between frames
        int index = indicator.ordinal();
        IndicatorText cached = this.indicatorTexts[index];
        if (cached == null || cached.snapshot() != snapshot || !cached.template().equals(settings.text())) {
            cached = new IndicatorText(snapshot, settings.text(), EarlyLoadingUsageIndicator.sanitizeText(indicator.formatText(settings.text(), snapshot)));
            this.indicatorTexts[index] = cached;
        }
        String text = cached.text();
        float textScale = USAGE_INDICATOR_TEXT_BASE_SCALE * Math.max(USAGE_INDICATOR_TEXT_MIN_UI_SCALE, uiScale) * settings.textScale();
        float guiAdjustedScale = textScale * metrics.guiScaleFactor();
        if (text.isEmpty() || guiAdjustedScale <= 0.0f) {
            return;
        }
        float textWidth = this.font.width(text) * textScale;
        float textX = centerX - textWidth / 2.0f;
        this.usageIndicatorTextBounds.put(indicator, new ElementBounds(metrics.toGui(textX), metrics.toGui(top), metrics.toGui(textWidth), metrics.toGui(this.font.lineHeight * textScale)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(metrics.toGui(textX), metrics.toGui(top));
        graphics.pose().scale(guiAdjustedScale, guiAdjustedScale);
        graphics.text(this.font, text, 0, 0, settings.textColor(), false);
        graphics.pose().popMatrix();
    }

    private void renderElementHoverIndicators(GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        if (this.elementGeometries.isEmpty()) {
            return;
        }
        int hoverColor = UIBase.getUITheme().layout_editor_element_border_color_normal.getColorInt();
        int selectedColor = UIBase.getUITheme().layout_editor_element_border_color_selected.getColorInt();
        for (SelectableElement element : SelectableElement.values()) {
            ElementGeometry geometry = this.elementGeometries.get(element);
            if (geometry == null) {
                continue;
            }
            boolean isSelected = element == this.selectedElement;
            EarlyLoadingUsageIndicator indicator = element.usageIndicator();
            boolean hovered = (indicator != null) ? isUsageIndicatorHovered(indicator, mouseX, mouseY) : geometry.bounds().contains(mouseX, mouseY);
            ContextMenu menu = getContextMenuFor(element);
            boolean menuOpen = menu != null && menu.isOpen();
            if (!isSelected && !hovered && !menuOpen) {
                continue;
            }
            int color = isSelected ? selectedColor : hoverColor;
            drawEditorHoverBorder(graphics, geometry.bounds(), color);
            if (isSelected) {
                drawResizeHandles(graphics, geometry.bounds(), color);
            }
        }
    }

    private void updateCursorForResizeHandles(double mouseX, double mouseY) {
        if (this.selectedElement == null) {
            return;
        }
        ElementGeometry geometry = this.elementGeometries.get(this.selectedElement);
        if (geometry == null) {
            return;
        }
        ResizeHandle hoveredHandle = detectHandle(geometry.bounds(), mouseX, mouseY);
        if (hoveredHandle == null) {
            return;
        }
        CursorHandler.setClientTickCursor(resolveCursorForHandle(hoveredHandle));
    }

    private void drawEditorHoverBorder(GuiGraphicsExtractor graphics, ElementBounds bounds, int argbColor) {
        int left = Math.round(bounds.x());
        int top = Math.round(bounds.y());
        int right = Math.round(bounds.x() + bounds.width());
        int bottom = Math.round(bounds.y() + bounds.height());
        if ((right - left) < 2 || (bottom - top) < 2) {
            return;
        }
        graphics.fill(left + 1, top, right - 1, top + 1, argbColor);
        graphics.fill(left + 1, bottom - 1, right - 1, bottom, argbColor);
        graphics.fill(left, top, left + 1, bottom, argbColor);
        graphics.fill(right - 1, top, right, bottom, argbColor);
    }

    private void drawResizeHandles(GuiGraphicsExtractor graphics, ElementBounds bounds, int argbColor) {
        int half = RESIZE_HANDLE_SIZE / 2;
        float left = bounds.x();
        float top = bounds.y();
        float right = bounds.x() + bounds.width();
        float bottom = bounds.y() + bounds.height();
        float centerX = (left + right) / 2.0f;
        float centerY = (top + bottom) / 2.0f;
        drawHandle(graphics, left, top, half, argbColor);
        drawHandle(graphics, centerX, top, half, argbColor);
        drawHandle(graphics, right, top, half, argbColor);
        drawHandle(graphics, left, centerY, half, argbColor);
        drawHandle(graphics, right, centerY, half, argbColor);
        drawHandle(graphics, left, bottom, half, argbColor);
        drawHandle(graphics, centerX, bottom, half, argbColor);
        drawHandle(graphics, right, bottom, half, argbColor);
    }

    private void drawHandle(GuiGraphicsExtractor graphics, float centerX, float centerY, int half, int color) {
        int cx = Math.round(centerX);
        int cy = Math.round(centerY);
        graphics.fill(cx - half, cy - half, cx + half, cy + half, color);
    }

    private void renderWatermark(GuiGraphicsExtractor graphics, RenderMetrics metrics, @Nullable ResourceSupplier<ITexture> supplier, int configuredWidth, int configuredHeight,
                                 int offsetX, int offsetY, WatermarkAnchor anchor, float uiScale) {
        TextureInfo texture = fetchTexture(supplier);
        boolean hasTexture = texture.isValid();
        int fallbackWidth = hasTexture && texture.width() > 0 ? texture.width() : WATERMARK_PLACEHOLDER_SIZE;
        int fallbackHeight = hasTexture && texture.height() > 0 ? texture.height() : WATERMARK_PLACEHOLDER_SIZE;
        float width = Math.max(1.0f, (configuredWidth > 0 ? configuredWidth : fallbackWidth) * uiScale);
        float height = Math.max(1.0f, (configuredHeight > 0 ? configuredHeight : fallbackHeight) * uiScale);
        float scaledOffsetX = offsetX * uiScale;
        float scaledOffsetY = offsetY * uiScale;
        float x;
        float y;
        switch (anchor) {
            case TOP_LEFT -> {
                x = scaledOffsetX;
                y = scaledOffsetY;
            }
            case TOP_RIGHT -> {
                x = metrics.absoluteWidth() - width + scaledOffsetX;
                y = scaledOffsetY;
            }
            case BOTTOM_LEFT -> {
                x = scaledOffsetX;
                y = metrics.absoluteHeight() - height + scaledOffsetY;
            }
            case BOTTOM_RIGHT -> {
                x = metrics.absoluteWidth() - width + scaledOffsetX;
                y = metrics.absoluteHeight() - height + scaledOffsetY;
            }
            default -> {
                x = scaledOffsetX;
                y = scaledOffsetY;
            }
        }
        float guiX = metrics.toGui(x);
        float guiY = metrics.toGui(y);
        float guiWidth = metrics.toGui(width);
        float guiHeight = metrics.toGui(height);
        ElementBounds bounds = new ElementBounds(guiX, guiY, guiWidth, guiHeight);
        this.watermarkBounds.put(anchor, bounds);
        registerElementGeometry(SelectableElement.fromAnchor(anchor), bounds, x, y, width, height);
        if (hasTexture) {
            drawTexture(graphics, texture, guiX, guiY, guiWidth, guiHeight);
        } else {
            drawPlaceholderOverlay(graphics, guiX, guiY, guiWidth, guiHeight);
        }
    }

    private void renderLoggerOverlay(GuiGraphicsExtractor graphics, RenderMetrics metrics, float uiScale) {
        if (this.visualOptions.hideLogger() || this.font == null) {
            return;
        }
        long now = Util.getNanos();
        updateLoggerMessages(now);
        List<LoggerLine> lines = collectLoggerLines(now);
        if (lines.isEmpty()) {
            return;
        }
        int visible = Math.min(lines.size(), LOGGER_MAX_VISIBLE_LINES);
        int startIndex = lines.size() - visible;
        float effectiveScale = Math.max(LOGGER_MIN_UI_SCALE, uiScale);
        float textScale = LOGGER_BASE_TEXT_SCALE * effectiveScale;
        float lineHeight = LOGGER_LINE_HEIGHT * textScale;
        float margin = LOGGER_MARGIN * textScale;
        float totalHeight = visible * lineHeight;
        float startY = metrics.absoluteHeight() - totalHeight - margin;
        if (startY < margin) {
            startY = margin;
        }
        float x = margin;
        for (int idx = 0; idx < visible; idx++) {
            LoggerLine line = lines.get(startIndex + idx);
            float y = startY + idx * lineHeight;
            drawLoggerLine(graphics, metrics, line.text(), x, y, line.alpha(), textScale);
        }
    }

    private void drawLoggerLine(GuiGraphicsExtractor graphics, RenderMetrics metrics, String text, float x, float y, float alpha, float textScale) {
        if (text.isEmpty() || alpha <= 0.0f || this.font == null) {
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(metrics.toGui(x), metrics.toGui(y));
        float guiAdjustedScale = textScale * metrics.guiScaleFactor();
        if (guiAdjustedScale <= 0.0f) {
            graphics.pose().popMatrix();
            return;
        }
        graphics.pose().scale(guiAdjustedScale, guiAdjustedScale);
        graphics.text(this.font, text, 0, 0, toArgb(this.colorScheme.foreground(), alpha), false);
        graphics.pose().popMatrix();
    }

    private List<LoggerLine> collectLoggerLines(long now) {
        List<LoggerLine> result = new ArrayList<>();
        for (int i = this.loggerMessages.size() - 1; i >= 0; i--) {
            DebugLoggerMessage message = this.loggerMessages.get(i);
            int reverseIndex = this.loggerMessages.size() - i;
            int ageMillis = (int) ((now - message.createdAtNanos()) / 1_000_000L);
            float fade = computeLoggerFade(ageMillis, reverseIndex);
            if (fade <= 0.01f) {
                continue;
            }
            String sanitized = sanitizeLogMessage(message.text());
            if (sanitized.isEmpty()) {
                continue;
            }
            result.add(new LoggerLine(sanitized, fade));
        }
        return result;
    }

    private void updateLoggerMessages(long now) {
        if (this.loggerMessages.isEmpty()) {
            this.loggerMessages.add(new DebugLoggerMessage(LOGGER_DEBUG_MESSAGE_POOL[0], now));
            this.lastLoggerMessageNanos = now;
            return;
        }
        if ((now - this.lastLoggerMessageNanos) < LOGGER_DEBUG_MESSAGE_INTERVAL_NANOS) {
            return;
        }
        this.lastLoggerMessageNanos = now;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String message = LOGGER_DEBUG_MESSAGE_POOL[random.nextInt(LOGGER_DEBUG_MESSAGE_POOL.length)];
        this.loggerMessages.add(new DebugLoggerMessage(message, now));
        if (this.loggerMessages.size() > LOGGER_MAX_VISIBLE_LINES * 2) {
            this.loggerMessages.remove(0);
        }
    }

    private void drawIndeterminateProgress(GuiGraphicsExtractor graphics, float x, float y, float width, float height,
                                           ProgressFrameMetrics frameMetrics, TextureInfo progressTexture) {
        float start = this.indeterminateOffset;
        float end = start + INDETERMINATE_SEGMENT_WIDTH;
        if (end <= 1.0f) {
            drawProgressSegment(graphics, x, y, width, height, start, end, frameMetrics, progressTexture);
        } else {
            drawProgressSegment(graphics, x, y, width, height, start, 1.0f, frameMetrics, progressTexture);
            drawProgressSegment(graphics, x, y, width, height, 0.0f, end - 1.0f, frameMetrics, progressTexture);
        }
    }

    private void drawProgressSegment(GuiGraphicsExtractor graphics, float baseX, float baseY, float width, float height,
                                     float start, float end, ProgressFrameMetrics frameMetrics, TextureInfo progressTexture) {
        if (end <= start) {
            return;
        }
        if (progressTexture.isValid()) {
            drawProgressTextureClipped(graphics, progressTexture, baseX, baseY, width, height, start, end);
        } else if (frameMetrics != null) {
            drawVanillaProgressSegment(graphics, baseX, baseY, width, height, start, end, frameMetrics);
        } else {
            float segmentWidth = width * (end - start);
            float segmentX = baseX + width * start;
            drawSolidRect(graphics, segmentX, baseY, segmentWidth, height, this.colorScheme.foreground(), 1.0f);
        }
    }

    private ProgressFrameMetrics computeProgressFrameMetrics(float width, float height) {
        float safeWidth = Math.max(1.0f, width);
        float safeHeight = Math.max(1.0f, height);
        float maxBorder = Math.min(safeWidth, safeHeight) / 2.0f;
        float border = Math.min(1.0f, maxBorder);
        float horizontalInset = Math.min(2.0f, Math.max(border, (safeWidth - border * 2.0f) / 2.0f));
        float verticalInset = Math.min(2.0f, Math.max(border, (safeHeight - border * 2.0f) / 2.0f));
        return new ProgressFrameMetrics(border, horizontalInset, verticalInset);
    }

    private void drawVanillaProgressFrame(GuiGraphicsExtractor graphics, float baseX, float baseY, float width, float height,
                                          ProgressFrameMetrics metrics) {
        if (metrics == null) {
            return;
        }
        Color color = this.colorScheme.foreground();
        float border = Math.max(0.0f, metrics.borderThickness());
        float horizontalWidth = Math.max(border, width - border * 2.0f);
        drawSolidRect(graphics, baseX, baseY, border, height, color, 1.0f);
        drawSolidRect(graphics, baseX + width - border, baseY, border, height, color, 1.0f);
        drawSolidRect(graphics, baseX + border, baseY, horizontalWidth, border, color, 1.0f);
        drawSolidRect(graphics, baseX + border, baseY + height - border, horizontalWidth, border, color, 1.0f);
    }

    private void drawVanillaProgressSegment(GuiGraphicsExtractor graphics, float baseX, float baseY, float width, float height,
                                            float start, float end, ProgressFrameMetrics metrics) {
        if (metrics == null) {
            return;
        }
        float clampedStart = Mth.clamp(start, 0.0f, 1.0f);
        float clampedEnd = Mth.clamp(end, 0.0f, 1.0f);
        if (clampedEnd <= clampedStart) {
            return;
        }
        float innerLeft = baseX + metrics.horizontalInset();
        float innerRight = baseX + width - metrics.horizontalInset();
        float innerWidth = Math.max(0.0f, innerRight - innerLeft);
        if (innerWidth <= 0.0f) {
            return;
        }
        float x0 = innerLeft + innerWidth * clampedStart;
        float x1 = innerLeft + innerWidth * clampedEnd;
        float segmentWidth = Math.max(0.0f, x1 - x0);
        float innerTop = baseY + metrics.verticalInset();
        float innerHeight = Math.max(0.0f, height - metrics.verticalInset() * 2.0f);
        if (segmentWidth <= 0.0f || innerHeight <= 0.0f) {
            return;
        }
        drawSolidRect(graphics, x0, innerTop, segmentWidth, innerHeight, this.colorScheme.foreground(), 1.0f);
    }

    private void drawProgressTextureClipped(GuiGraphicsExtractor graphics, TextureInfo texture, float baseX, float baseY, float width, float height, float start, float end) {
        float segmentStart = baseX + width * start;
        float segmentEnd = baseX + width * end;
        int clipMinX = Math.round(Math.min(segmentStart, segmentEnd));
        int clipMaxX = Math.round(Math.max(segmentStart, segmentEnd));
        int clipMinY = Math.round(baseY);
        int clipMaxY = Math.round(baseY + height);
        if (clipMaxX <= clipMinX || clipMaxY <= clipMinY) {
            return;
        }
        graphics.enableScissor(clipMinX, clipMinY, clipMaxX, clipMaxY);
        try {
            drawTexture(graphics, texture, baseX, baseY, width, height);
        } finally {
            graphics.disableScissor();
        }
    }

    private void drawTexture(GuiGraphicsExtractor graphics, TextureInfo texture, float x, float y, float width, float height) {
        if (!texture.isValid()) {
            return;
        }
        int drawWidth = Math.max(1, Math.round(width));
        int drawHeight = Math.max(1, Math.round(height));
        int drawX = Math.round(x);
        int drawY = Math.round(y);
        Identifier tex = texture.location();
        if (tex == null) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, tex, drawX, drawY, 0.0f, 0.0f, drawWidth, drawHeight, drawWidth, drawHeight);
    }

    private void drawBundledMojangLogo(GuiGraphicsExtractor graphics, TextureInfo texture, float x, float y, float width, float height) {
        if (!texture.isValid()) {
            return;
        }
        int drawX = Math.round(x);
        int drawY = Math.round(y);
        int totalWidth = Math.max(1, Math.round(width));
        int totalHeight = Math.max(1, Math.round(height));
        int leftWidth = Math.max(1, totalWidth / 2);
        int rightWidth = Math.max(1, totalWidth - leftWidth);
        int textureWidth = Math.max(1, texture.width());
        int textureHeight = Math.max(1, texture.height());
        int topPixels = Math.max(1, textureHeight / 2);
        int bottomPixels = Math.max(1, textureHeight - topPixels);
        Identifier tex = texture.location();
        if (tex == null) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, tex, drawX, drawY, -MOJANG_LOGO_U_OVERLAP, 0.0f, leftWidth, totalHeight, textureWidth, topPixels, textureWidth, textureHeight);
        graphics.blit(RenderPipelines.GUI_TEXTURED, tex, drawX + leftWidth, drawY, MOJANG_LOGO_U_OVERLAP, topPixels, rightWidth, totalHeight, textureWidth, bottomPixels, textureWidth, textureHeight);
    }

    private void drawSolidRect(GuiGraphicsExtractor graphics, float x, float y, float width, float height, Color color, float alpha) {
        drawSolidRect(graphics, x, y, width, height, toArgb(color, alpha));
    }

    private void drawSolidRect(GuiGraphicsExtractor graphics, float x, float y, float width, float height, int argb) {
        int left = Math.round(x);
        int top = Math.round(y);
        int right = Math.max(left + 1, Math.round(x + width));
        int bottom = Math.max(top + 1, Math.round(y + height));
        graphics.fill(left, top, right, bottom, argb);
    }

    private void drawOutline(GuiGraphicsExtractor graphics, float x, float y, float width, float height, Color color, float alpha) {
        int argb = toArgb(color, alpha);
        int left = Math.round(x);
        int top = Math.round(y);
        int right = Math.max(left + 1, Math.round(x + width));
        int bottom = Math.max(top + 1, Math.round(y + height));
        graphics.fill(left, top, right, top + 1, argb);
        graphics.fill(left, bottom - 1, right, bottom, argb);
        graphics.fill(left, top, left + 1, bottom, argb);
        graphics.fill(right - 1, top, right, bottom, argb);
    }

    private void drawPlaceholderOverlay(GuiGraphicsExtractor graphics, float x, float y, float width, float height) {
        if (width <= 1.0f || height <= 1.0f) {
            return;
        }
        Color faded = this.colorScheme.foreground().withBrightness(0.4f);
        drawSolidRect(graphics, x, y, width, height, faded, 0.25f);
        drawOutline(graphics, x, y, width, height, this.colorScheme.foreground(), 0.6f);

        int left = Math.round(x);
        int top = Math.round(y);
        int right = Math.max(left + 1, Math.round(x + width));
        int bottom = Math.max(top + 1, Math.round(y + height));
        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + width / 2.0f, y + height / 2.0f);
        graphics.pose().rotate(-45.0f * Mth.DEG_TO_RAD);
        float span = (float) Math.hypot(width, height) + 20.0f;
        float stripeSpacing = 20.0f;
        float stripeThickness = 6.0f;
        int stripeColor = toArgb(this.colorScheme.foreground(), 0.45f);
        for (float offset = -span; offset <= span; offset += stripeSpacing) {
            int minX = Math.round(offset - stripeThickness / 2.0f);
            int maxX = Math.round(offset + stripeThickness / 2.0f);
            graphics.fill(minX, Math.round(-span), maxX, Math.round(span), stripeColor);
        }
        graphics.pose().popMatrix();
        graphics.disableScissor();
    }

    private void registerElementGeometry(SelectableElement element, ElementBounds bounds, float absoluteX, float absoluteY, float absoluteWidth, float absoluteHeight) {
        this.elementGeometries.put(element, new ElementGeometry(bounds, absoluteX, absoluteY, absoluteWidth, absoluteHeight));
    }

    @Nullable
    private SelectableElement hitTestElement(double mouseX, double mouseY) {
        // Usage indicators get rendered on top of the other elements, so they get hit first
        EarlyLoadingUsageIndicator hoveredIndicator = hitTestUsageIndicator(mouseX, mouseY);
        if (hoveredIndicator != null) {
            return SelectableElement.fromUsageIndicator(hoveredIndicator);
        }
        if (this.progressBarBounds != null && this.progressBarBounds.contains(mouseX, mouseY)) {
            return SelectableElement.PROGRESS_BAR;
        }
        if (this.logoBounds != null && this.logoBounds.contains(mouseX, mouseY)) {
            return SelectableElement.LOGO;
        }
        for (WatermarkAnchor anchor : WatermarkAnchor.values()) {
            ElementBounds bounds = this.watermarkBounds.get(anchor);
            if (bounds != null && bounds.contains(mouseX, mouseY)) {
                return SelectableElement.fromAnchor(anchor);
            }
        }
        return null;
    }

    @Nullable
    private EarlyLoadingUsageIndicator hitTestUsageIndicator(double mouseX, double mouseY) {
        // Reverse render order, so the indicator rendered last (on top) wins when they overlap
        EarlyLoadingUsageIndicator[] indicators = EarlyLoadingUsageIndicator.values();
        for (int i = indicators.length - 1; i >= 0; i--) {
            if (isUsageIndicatorHovered(indicators[i], mouseX, mouseY)) {
                return indicators[i];
            }
        }
        return null;
    }

    private boolean isUsageIndicatorHovered(EarlyLoadingUsageIndicator indicator, double mouseX, double mouseY) {
        ElementBounds bounds = this.usageIndicatorBounds.get(indicator);
        ElementBounds textBounds = this.usageIndicatorTextBounds.get(indicator);
        return (bounds != null && bounds.contains(mouseX, mouseY)) || (textBounds != null && textBounds.contains(mouseX, mouseY));
    }

    private void setSelectedElement(@Nullable SelectableElement element) {
        if (this.selectedElement == element) {
            return;
        }
        this.selectedElement = element;
        this.activeResize = null;
        this.activeMove = null;
        this.pendingMove = null;
        if (element == null) {
            return;
        }
    }

    private boolean tryBeginResize(double mouseX, double mouseY) {
        if (this.selectedElement == null) {
            return false;
        }
        ElementGeometry geometry = this.elementGeometries.get(this.selectedElement);
        if (geometry == null) {
            return false;
        }
        ResizeHandle handle = detectHandle(geometry.bounds(), mouseX, mouseY);
        if (handle == null) {
            return false;
        }
        float left = geometry.absoluteX();
        float top = geometry.absoluteY();
        float width = geometry.width();
        float height = geometry.height();
        float right = left + width;
        float bottom = top + height;
        this.activeMove = null;
        this.pendingMove = null;
        this.activeResize = new ResizeSession(this.selectedElement, handle, left, top, right, bottom, width, height);
        closeAllContextMenus();
        return true;
    }

    private void prepareMoveSession(SelectableElement element, double mouseX, double mouseY) {
        if (this.lastRenderMetrics == null) {
            this.activeMove = null;
            this.pendingMove = null;
            return;
        }
        ElementGeometry geometry = this.elementGeometries.get(element);
        if (geometry == null) {
            this.activeMove = null;
            this.pendingMove = null;
            return;
        }
        float guiFactor = Math.max(this.lastRenderMetrics.guiScaleFactor(), 0.0001f);
        float mouseAbsX = (float) (mouseX / guiFactor);
        float mouseAbsY = (float) (mouseY / guiFactor);
        float grabOffsetX = mouseAbsX - geometry.absoluteX();
        float grabOffsetY = mouseAbsY - geometry.absoluteY();
        this.activeResize = null;
        this.activeMove = null;
        this.pendingMove = new PendingMove(element, mouseAbsX, mouseAbsY, grabOffsetX, grabOffsetY, geometry.width(), geometry.height());
    }

    private void ensureMoveSessionStarted(double mouseX, double mouseY) {
        if (this.pendingMove == null || this.lastRenderMetrics == null) {
            return;
        }
        float guiFactor = Math.max(this.lastRenderMetrics.guiScaleFactor(), 0.0001f);
        float mouseAbsX = (float) (mouseX / guiFactor);
        float mouseAbsY = (float) (mouseY / guiFactor);
        float deltaX = Math.abs(mouseAbsX - this.pendingMove.initialMouseX());
        float deltaY = Math.abs(mouseAbsY - this.pendingMove.initialMouseY());
        if (deltaX < ELEMENT_DRAG_CRUMPLE_ZONE && deltaY < ELEMENT_DRAG_CRUMPLE_ZONE) {
            return;
        }
        this.activeMove = new MoveSession(
                this.pendingMove.element(),
                this.pendingMove.grabOffsetX(),
                this.pendingMove.grabOffsetY(),
                this.pendingMove.width(),
                this.pendingMove.height()
        );
        this.pendingMove = null;
    }

    @Nullable
    private ResizeHandle detectHandle(ElementBounds bounds, double mouseX, double mouseY) {
        int half = RESIZE_HANDLE_SIZE / 2;
        float left = bounds.x();
        float top = bounds.y();
        float right = bounds.x() + bounds.width();
        float bottom = bounds.y() + bounds.height();
        float centerX = (left + right) / 2.0f;
        float centerY = (top + bottom) / 2.0f;
        if (isWithinHandle(left, top, mouseX, mouseY, half)) {
            return ResizeHandle.TOP_LEFT;
        }
        if (isWithinHandle(right, top, mouseX, mouseY, half)) {
            return ResizeHandle.TOP_RIGHT;
        }
        if (isWithinHandle(left, bottom, mouseX, mouseY, half)) {
            return ResizeHandle.BOTTOM_LEFT;
        }
        if (isWithinHandle(right, bottom, mouseX, mouseY, half)) {
            return ResizeHandle.BOTTOM_RIGHT;
        }
        if (isWithinHandle(centerX, top, mouseX, mouseY, half)) {
            return ResizeHandle.TOP;
        }
        if (isWithinHandle(centerX, bottom, mouseX, mouseY, half)) {
            return ResizeHandle.BOTTOM;
        }
        if (isWithinHandle(left, centerY, mouseX, mouseY, half)) {
            return ResizeHandle.LEFT;
        }
        if (isWithinHandle(right, centerY, mouseX, mouseY, half)) {
            return ResizeHandle.RIGHT;
        }
        return null;
    }

    private boolean isWithinHandle(float centerX, float centerY, double mouseX, double mouseY, int half) {
        double minX = centerX - half;
        double maxX = centerX + half;
        double minY = centerY - half;
        double maxY = centerY + half;
        return mouseX >= minX && mouseX <= maxX && mouseY >= minY && mouseY <= maxY;
    }

    private static long resolveCursorForHandle(ResizeHandle handle) {
        boolean horizontal = handle.adjustsLeft() || handle.adjustsRight();
        boolean vertical = handle.adjustsTop() || handle.adjustsBottom();
        if (horizontal && vertical) {
            return CursorHandler.CURSOR_RESIZE_ALL;
        }
        return horizontal ? CursorHandler.CURSOR_RESIZE_HORIZONTAL : CursorHandler.CURSOR_RESIZE_VERTICAL;
    }

    private void handleResizeDrag(double mouseX, double mouseY, MouseButtonEvent event) {
        if (this.activeResize == null || this.lastRenderMetrics == null) {
            return;
        }
        float guiFactor = Math.max(this.lastRenderMetrics.guiScaleFactor(), 0.0001f);
        float mouseAbsX = (float) (mouseX / guiFactor);
        float mouseAbsY = (float) (mouseY / guiFactor);
        float clampedX = Mth.clamp(mouseAbsX, 0.0f, this.lastRenderMetrics.absoluteWidth());
        float clampedY = Mth.clamp(mouseAbsY, 0.0f, this.lastRenderMetrics.absoluteHeight());
        float left = this.activeResize.initialLeft();
        float right = this.activeResize.initialRight();
        if (this.activeResize.handle().adjustsLeft()) {
            left = Math.min(clampedX, this.activeResize.initialRight() - MIN_RESIZE_SIZE);
        }
        if (this.activeResize.handle().adjustsRight()) {
            right = Math.max(clampedX, left + MIN_RESIZE_SIZE);
        }
        float top = this.activeResize.initialTop();
        float bottom = this.activeResize.initialBottom();
        if (this.activeResize.handle().adjustsTop()) {
            top = Math.min(clampedY, this.activeResize.initialBottom() - MIN_RESIZE_SIZE);
        }
        if (this.activeResize.handle().adjustsBottom()) {
            bottom = Math.max(clampedY, top + MIN_RESIZE_SIZE);
        }
        RectBounds bounds = maybeLockAspectRatio(new RectBounds(left, top, right, bottom), event);
        left = bounds.left();
        top = bounds.top();
        right = bounds.right();
        bottom = bounds.bottom();
        float width = Math.max(MIN_RESIZE_SIZE, right - left);
        float height = Math.max(MIN_RESIZE_SIZE, bottom - top);
        applyResizedGeometry(this.activeResize.element(), left, top, width, height);
    }

    private void handleMoveDrag(double mouseX, double mouseY, MouseButtonEvent event) {
        if (this.activeMove == null || this.lastRenderMetrics == null) {
            return;
        }
        float guiFactor = Math.max(this.lastRenderMetrics.guiScaleFactor(), 0.0001f);
        float mouseAbsX = (float) (mouseX / guiFactor);
        float mouseAbsY = (float) (mouseY / guiFactor);
        float newLeft = mouseAbsX - this.activeMove.grabOffsetX();
        float newTop = mouseAbsY - this.activeMove.grabOffsetY();
        float width = this.activeMove.width();
        float height = this.activeMove.height();
        float maxLeft = Math.max(0.0f, this.lastRenderMetrics.absoluteWidth() - width);
        float maxTop = Math.max(0.0f, this.lastRenderMetrics.absoluteHeight() - height);
        newLeft = Mth.clamp(newLeft, 0.0f, maxLeft);
        newTop = Mth.clamp(newTop, 0.0f, maxTop);
        applyResizedGeometry(this.activeMove.element(), newLeft, newTop, width, height);
    }

    private RectBounds maybeLockAspectRatio(RectBounds bounds, MouseButtonEvent event) {
        if (this.activeResize == null || this.lastRenderMetrics == null || !event.hasShiftDown()) {
            return bounds;
        }
        float initialWidth = Math.max(MIN_RESIZE_SIZE, this.activeResize.initialWidth());
        float initialHeight = Math.max(MIN_RESIZE_SIZE, this.activeResize.initialHeight());
        if (initialWidth <= 0.0f || initialHeight <= 0.0f) {
            return bounds;
        }
        float aspect = initialWidth / initialHeight;
        if (!Float.isFinite(aspect) || aspect <= 0.0f) {
            return bounds;
        }
        float width = Math.max(MIN_RESIZE_SIZE, bounds.right() - bounds.left());
        float height = Math.max(MIN_RESIZE_SIZE, bounds.bottom() - bounds.top());
        float targetHeight = width / aspect;
        float targetWidth = height * aspect;
        boolean canAdjustWidth = this.activeResize.handle().adjustsLeft() || this.activeResize.handle().adjustsRight();
        boolean canAdjustHeight = this.activeResize.handle().adjustsTop() || this.activeResize.handle().adjustsBottom();
        if (canAdjustWidth && !canAdjustHeight) {
            return adjustHeightForAspect(bounds, targetHeight);
        }
        if (!canAdjustWidth && canAdjustHeight) {
            return adjustWidthForAspect(bounds, targetWidth);
        }
        if (!canAdjustWidth && !canAdjustHeight) {
            return bounds;
        }
        float widthDiff = Math.abs(targetWidth - width);
        float heightDiff = Math.abs(targetHeight - height);
        if (!canAdjustHeight || widthDiff < heightDiff) {
            return adjustWidthForAspect(bounds, targetWidth);
        }
        return adjustHeightForAspect(bounds, targetHeight);
    }

    private RectBounds adjustWidthForAspect(RectBounds bounds, float desiredWidth) {
        if (this.lastRenderMetrics == null || this.activeResize == null) {
            return bounds;
        }
        float screenWidth = this.lastRenderMetrics.absoluteWidth();
        float width = Mth.clamp(desiredWidth, MIN_RESIZE_SIZE, screenWidth);
        float left = bounds.left();
        float right = bounds.right();
        ResizeHandle handle = this.activeResize.handle();
        boolean adjustsLeft = handle.adjustsLeft();
        boolean adjustsRight = handle.adjustsRight();
        if (adjustsLeft && !adjustsRight) {
            left = right - width;
        } else if (!adjustsLeft && adjustsRight) {
            right = left + width;
        } else if (adjustsLeft && adjustsRight) {
            float center = (left + right) / 2.0f;
            left = center - width / 2.0f;
            right = center + width / 2.0f;
        } else {
            right = left + width;
        }
        if (left < 0.0f) {
            float shift = -left;
            left = 0.0f;
            right += shift;
        }
        if (right > screenWidth) {
            float shift = right - screenWidth;
            right = screenWidth;
            left -= shift;
        }
        left = Mth.clamp(left, 0.0f, Math.max(0.0f, screenWidth - MIN_RESIZE_SIZE));
        right = Mth.clamp(right, left + MIN_RESIZE_SIZE, screenWidth);
        return new RectBounds(left, bounds.top(), right, bounds.bottom());
    }

    private RectBounds adjustHeightForAspect(RectBounds bounds, float desiredHeight) {
        if (this.lastRenderMetrics == null || this.activeResize == null) {
            return bounds;
        }
        float screenHeight = this.lastRenderMetrics.absoluteHeight();
        float height = Mth.clamp(desiredHeight, MIN_RESIZE_SIZE, screenHeight);
        float top = bounds.top();
        float bottom = bounds.bottom();
        ResizeHandle handle = this.activeResize.handle();
        boolean adjustsTop = handle.adjustsTop();
        boolean adjustsBottom = handle.adjustsBottom();
        if (adjustsTop && !adjustsBottom) {
            top = bottom - height;
        } else if (!adjustsTop && adjustsBottom) {
            bottom = top + height;
        } else if (adjustsTop && adjustsBottom) {
            float center = (top + bottom) / 2.0f;
            top = center - height / 2.0f;
            bottom = center + height / 2.0f;
        } else {
            bottom = top + height;
        }
        if (top < 0.0f) {
            float shift = -top;
            top = 0.0f;
            bottom += shift;
        }
        if (bottom > screenHeight) {
            float shift = bottom - screenHeight;
            bottom = screenHeight;
            top -= shift;
        }
        top = Mth.clamp(top, 0.0f, Math.max(0.0f, screenHeight - MIN_RESIZE_SIZE));
        bottom = Mth.clamp(bottom, top + MIN_RESIZE_SIZE, screenHeight);
        return new RectBounds(bounds.left(), top, bounds.right(), bottom);
    }

    private void applyResizedGeometry(SelectableElement element, float newLeft, float newTop, float newWidth, float newHeight) {
        if (this.lastRenderMetrics == null) {
            return;
        }
        float uiScale = Math.max(0.001f, this.lastUiScale);
        Options options = DrippyLoadingScreen.getOptions();
        float screenWidth = this.lastRenderMetrics.absoluteWidth();
        float screenHeight = this.lastRenderMetrics.absoluteHeight();
        switch (element) {
            case LOGO -> {
                int widthConfig = Math.max(1, Math.round(newWidth / uiScale));
                int heightConfig = Math.max(1, Math.round(newHeight / uiScale));
                float midpoint = (screenWidth - newWidth) / 2.0f;
                int offsetX = Math.round((newLeft - midpoint) / uiScale);
                float baseline = screenHeight * 0.35f;
                int offsetY = Math.round((newTop - baseline) / uiScale);
                applyOptionChange(() -> {
                    options.earlyLoadingLogoWidth.setValue(widthConfig);
                    options.earlyLoadingLogoHeight.setValue(heightConfig);
                    options.earlyLoadingLogoPositionOffsetX.setValue(offsetX);
                    options.earlyLoadingLogoPositionOffsetY.setValue(offsetY);
                });
            }
            case PROGRESS_BAR -> {
                int widthConfig = Math.max(32, Math.round(newWidth / uiScale));
                int heightConfig = Math.max(6, Math.round(newHeight / uiScale));
                float midpoint = (screenWidth - newWidth) / 2.0f;
                int offsetX = Math.round((newLeft - midpoint) / uiScale);
                float defaultY = this.lastProgressDefaultY;
                if (!Float.isFinite(defaultY)) {
                    defaultY = newTop;
                }
                int offsetY = Math.round((newTop - defaultY) / uiScale);
                applyOptionChange(() -> {
                    options.earlyLoadingBarWidth.setValue(widthConfig);
                    options.earlyLoadingBarHeight.setValue(heightConfig);
                    options.earlyLoadingBarPositionOffsetX.setValue(offsetX);
                    options.earlyLoadingBarPositionOffsetY.setValue(offsetY);
                });
            }
            case WATERMARK_TOP_LEFT, WATERMARK_TOP_RIGHT, WATERMARK_BOTTOM_LEFT, WATERMARK_BOTTOM_RIGHT -> {
                WatermarkAnchor anchor = element.watermarkAnchor();
                if (anchor == null) {
                    return;
                }
                WatermarkOptionAccess access = resolveWatermarkOptions(options, anchor);
                int widthConfig = Math.max(1, Math.round(newWidth / uiScale));
                int heightConfig = Math.max(1, Math.round(newHeight / uiScale));
                int offsetX;
                int offsetY;
                switch (anchor) {
                    case TOP_LEFT -> {
                        offsetX = Math.round(newLeft / uiScale);
                        offsetY = Math.round(newTop / uiScale);
                    }
                    case TOP_RIGHT -> {
                        offsetX = Math.round((newLeft - (screenWidth - newWidth)) / uiScale);
                        offsetY = Math.round(newTop / uiScale);
                    }
                    case BOTTOM_LEFT -> {
                        offsetX = Math.round(newLeft / uiScale);
                        offsetY = Math.round((newTop - (screenHeight - newHeight)) / uiScale);
                    }
                    case BOTTOM_RIGHT -> {
                        offsetX = Math.round((newLeft - (screenWidth - newWidth)) / uiScale);
                        offsetY = Math.round((newTop - (screenHeight - newHeight)) / uiScale);
                    }
                    default -> {
                        offsetX = 0;
                        offsetY = 0;
                    }
                }
                applyOptionChange(() -> {
                    access.width.setValue(widthConfig);
                    access.height.setValue(heightConfig);
                    access.offsetX.setValue(offsetX);
                    access.offsetY.setValue(offsetY);
                });
            }
            case CPU_INDICATOR, MEMORY_INDICATOR -> {
                EarlyLoadingUsageIndicator indicator = element.usageIndicator();
                if (indicator == null) {
                    return;
                }
                EarlyLoadingUsageIndicator.OptionAccess access = indicator.options(options);
                int widthConfig = Math.max(EarlyLoadingUsageIndicator.MIN_WIDTH, Math.round(newWidth / uiScale));
                int heightConfig = Math.max(EarlyLoadingUsageIndicator.MIN_HEIGHT, Math.round(newHeight / uiScale));
                // Indicators are anchored at the top center of the window
                int offsetX = Math.round((newLeft - (screenWidth - newWidth) / 2.0f) / uiScale);
                int offsetY = Math.round(newTop / uiScale);
                applyOptionChange(() -> {
                    access.width().setValue(widthConfig);
                    access.height().setValue(heightConfig);
                    access.offsetX().setValue(offsetX);
                    access.offsetY().setValue(offsetY);
                });
            }
        }
    }

    @Nullable
    private ContextMenu getContextMenuFor(SelectableElement element) {
        return switch (element) {
            case LOGO -> this.logoContextMenu;
            case PROGRESS_BAR -> this.progressBarContextMenu;
            case WATERMARK_TOP_LEFT -> this.watermarkContextMenus.get(WatermarkAnchor.TOP_LEFT);
            case WATERMARK_TOP_RIGHT -> this.watermarkContextMenus.get(WatermarkAnchor.TOP_RIGHT);
            case WATERMARK_BOTTOM_LEFT -> this.watermarkContextMenus.get(WatermarkAnchor.BOTTOM_LEFT);
            case WATERMARK_BOTTOM_RIGHT -> this.watermarkContextMenus.get(WatermarkAnchor.BOTTOM_RIGHT);
            case CPU_INDICATOR -> this.usageIndicatorContextMenus.get(EarlyLoadingUsageIndicator.CPU);
            case MEMORY_INDICATOR -> this.usageIndicatorContextMenus.get(EarlyLoadingUsageIndicator.MEMORY);
        };
    }

    private void rebuildContextMenus() {
        for (ContextMenu menu : this.contextMenus) {
            this.removeWidget(menu);
        }
        this.contextMenus.clear();
        this.watermarkContextMenus.clear();
        this.usageIndicatorContextMenus.clear();
        this.backgroundContextMenu = createBackgroundContextMenu();
        this.logoContextMenu = createLogoContextMenu();
        this.progressBarContextMenu = createProgressBarContextMenu();
        registerContextMenu(this.backgroundContextMenu);
        registerContextMenu(this.logoContextMenu);
        registerContextMenu(this.progressBarContextMenu);
        for (WatermarkAnchor anchor : WatermarkAnchor.values()) {
            ContextMenu menu = createWatermarkContextMenu(anchor);
            this.watermarkContextMenus.put(anchor, menu);
            registerContextMenu(menu);
        }
        for (EarlyLoadingUsageIndicator indicator : EarlyLoadingUsageIndicator.values()) {
            ContextMenu menu = createUsageIndicatorContextMenu(indicator);
            this.usageIndicatorContextMenus.put(indicator, menu);
            registerContextMenu(menu);
        }
    }

    private void registerContextMenu(@Nullable ContextMenu menu) {
        if (menu == null) {
            return;
        }
        this.contextMenus.add(menu);
        this.addRenderableWidget(menu);
    }

    private ContextMenu createBackgroundContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options options = DrippyLoadingScreen.getOptions();

        addImageChooserEntry(menu, "background_set_image", Component.translatable("drippyloadingscreen.early_loading.context.background.set_image"), options.earlyLoadingBackgroundTexturePath);
        menu.addValueCycleEntry("background_preserve_aspect_ratio",
                CommonCycles.cycleEnabledDisabled("drippyloadingscreen.early_loading.context.background.preserve_aspect_ratio", options.earlyLoadingBackgroundPreserveAspectRatio.getValue())
                        .addCycleListener(value -> applyOptionChange(() -> options.earlyLoadingBackgroundPreserveAspectRatio.setValue(value.getAsBoolean()))));

        menu.addSeparatorEntry("separator_after_image");

        ContextMenu windowSizeMenu = new ContextMenu();
        menu.addSubMenuEntry("background_window_size", Component.translatable("drippyloadingscreen.early_loading.context.background.window_size"), windowSizeMenu);
        addIntegerInputEntry(windowSizeMenu, "background_window_width", Component.translatable("drippyloadingscreen.early_loading.context.common.width"), options.earlyLoadingWindowWidth);
        addIntegerInputEntry(windowSizeMenu, "background_window_height", Component.translatable("drippyloadingscreen.early_loading.context.common.height"), options.earlyLoadingWindowHeight);

        menu.addSeparatorEntry("separator_before_window_title");

        addStringInputEntry(menu, "background_window_title", Component.translatable("drippyloadingscreen.early_loading.context.background.window_title"), options.earlyLoadingWindowTitle);

        menu.addSeparatorEntry("separator_after_window_title");

        menu.addValueCycleEntry("background_hide_logger",
                CommonCycles.cycleEnabledDisabled("drippyloadingscreen.early_loading.context.background.hide_logger", options.earlyLoadingHideLogger.getValue())
                        .addCycleListener(value -> applyOptionChange(() -> options.earlyLoadingHideLogger.setValue(value.getAsBoolean()))));
        return menu;

    }

    private ContextMenu createLogoContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options options = DrippyLoadingScreen.getOptions();

        addImageChooserEntry(menu, "logo_set_image", Component.translatable("drippyloadingscreen.early_loading.context.logo.set_image"), options.earlyLoadingLogoTexturePath);

        menu.addSeparatorEntry("separator_after_image");

        ContextMenu sizeMenu = new ContextMenu();
        menu.addSubMenuEntry("logo_size", Component.translatable("drippyloadingscreen.early_loading.context.logo.size"), sizeMenu);
        addIntegerInputEntry(sizeMenu, "logo_width", Component.translatable("drippyloadingscreen.early_loading.context.common.width"), options.earlyLoadingLogoWidth);
        addIntegerInputEntry(sizeMenu, "logo_height", Component.translatable("drippyloadingscreen.early_loading.context.common.height"), options.earlyLoadingLogoHeight);

        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry("logo_offset", Component.translatable("drippyloadingscreen.early_loading.context.logo.offset"), offsetMenu);
        addIntegerInputEntry(offsetMenu, "logo_offset_x", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_x"), options.earlyLoadingLogoPositionOffsetX);
        addIntegerInputEntry(offsetMenu, "logo_offset_y", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_y"), options.earlyLoadingLogoPositionOffsetY);

        menu.addSeparatorEntry("separator_after_offset");

        menu.addValueCycleEntry("logo_hide",
                CommonCycles.cycleEnabledDisabled("drippyloadingscreen.early_loading.context.common.hide_element", options.earlyLoadingHideLogo.getValue())
                        .addCycleListener(value -> applyOptionChange(() -> options.earlyLoadingHideLogo.setValue(value.getAsBoolean()))));

        menu.addSeparatorEntry("logo_separator_before_restore_aspect");
        menu.addClickableEntry("logo_restore_aspect", Component.translatable("drippyloadingscreen.early_loading.context.common.restore_aspect_ratio"),
                (ctx, entry) -> restoreLogoAspect(options)).addIsActiveSupplier((contextMenu, contextMenuEntry) -> hasCustomLogo(options));
        return menu;

    }

    private ContextMenu createProgressBarContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options options = DrippyLoadingScreen.getOptions();

        addImageChooserEntry(menu, "progress_set_background", Component.translatable("drippyloadingscreen.early_loading.context.progress.set_background"), options.earlyLoadingBarBackgroundTexturePath);
        addImageChooserEntry(menu, "progress_set_progress", Component.translatable("drippyloadingscreen.early_loading.context.progress.set_progress"), options.earlyLoadingBarProgressTexturePath);

        menu.addSeparatorEntry("separator_after_image");

        ContextMenu sizeMenu = new ContextMenu();
        menu.addSubMenuEntry("progress_size", Component.translatable("drippyloadingscreen.early_loading.context.progress.size"), sizeMenu);
        addIntegerInputEntry(sizeMenu, "progress_width", Component.translatable("drippyloadingscreen.early_loading.context.common.width"), options.earlyLoadingBarWidth);
        addIntegerInputEntry(sizeMenu, "progress_height", Component.translatable("drippyloadingscreen.early_loading.context.common.height"), options.earlyLoadingBarHeight);

        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry("progress_offset", Component.translatable("drippyloadingscreen.early_loading.context.progress.offset"), offsetMenu);
        addIntegerInputEntry(offsetMenu, "progress_offset_x", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_x"), options.earlyLoadingBarPositionOffsetX);
        addIntegerInputEntry(offsetMenu, "progress_offset_y", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_y"), options.earlyLoadingBarPositionOffsetY);

        menu.addSeparatorEntry("separator_after_offset");

        menu.addValueCycleEntry("progress_hide",
                CommonCycles.cycleEnabledDisabled("drippyloadingscreen.early_loading.context.common.hide_element", options.earlyLoadingHideBar.getValue())
                        .addCycleListener(value -> applyOptionChange(() -> options.earlyLoadingHideBar.setValue(value.getAsBoolean()))));

        menu.addSeparatorEntry("progress_separator_before_restore_aspect");
        menu.addClickableEntry("progress_restore_aspect", Component.translatable("drippyloadingscreen.early_loading.context.common.restore_aspect_ratio"),
                (ctx, entry) -> restoreProgressAspect(options)).addIsActiveSupplier((contextMenu, contextMenuEntry) -> canRestoreProgressAspect(options));
        return menu;

    }

    private ContextMenu createWatermarkContextMenu(WatermarkAnchor anchor) {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options options = DrippyLoadingScreen.getOptions();
        WatermarkOptionAccess access = resolveWatermarkOptions(options, anchor);
        String prefix = anchor.name().toLowerCase(Locale.ROOT);

        addImageChooserEntry(menu, prefix + "_set_image", Component.translatable("drippyloadingscreen.early_loading.context.watermark.set_image"), access.texturePath());

        menu.addSeparatorEntry("separator_after_image");

        ContextMenu sizeMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_size", Component.translatable("drippyloadingscreen.early_loading.context.watermark.size"), sizeMenu);
        addIntegerInputEntry(sizeMenu, prefix + "_width", Component.translatable("drippyloadingscreen.early_loading.context.common.width"), access.width());
        addIntegerInputEntry(sizeMenu, prefix + "_height", Component.translatable("drippyloadingscreen.early_loading.context.common.height"), access.height());

        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_offset", Component.translatable("drippyloadingscreen.early_loading.context.watermark.offset"), offsetMenu);
        addIntegerInputEntry(offsetMenu, prefix + "_offset_x", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_x"), access.offsetX());
        addIntegerInputEntry(offsetMenu, prefix + "_offset_y", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_y"), access.offsetY());

        menu.addSeparatorEntry(prefix + "_separator_before_restore_aspect");
        menu.addClickableEntry(prefix + "_restore_aspect", Component.translatable("drippyloadingscreen.early_loading.context.common.restore_aspect_ratio"),
                (ctx, entry) -> restoreWatermarkAspect(anchor)).addIsActiveSupplier((contextMenu, contextMenuEntry) -> hasCustomWatermarkTexture(anchor));

        return menu;

    }

    private ContextMenu createUsageIndicatorContextMenu(EarlyLoadingUsageIndicator indicator) {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        EarlyLoadingUsageIndicator.OptionAccess access = indicator.options(DrippyLoadingScreen.getOptions());
        String prefix = indicator.getKey() + "_indicator";
        String keyBase = "drippyloadingscreen.early_loading.context.usage_indicator";

        addImageChooserEntry(menu, prefix + "_set_background", Component.translatable(keyBase + ".set_background"), access.backgroundTexturePath());
        addImageChooserEntry(menu, prefix + "_set_fill", Component.translatable(keyBase + ".set_fill"), access.fillTexturePath());

        menu.addSeparatorEntry(prefix + "_separator_after_image");

        ContextMenu sizeMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_size", Component.translatable(keyBase + ".size"), sizeMenu);
        addIntegerInputEntry(sizeMenu, prefix + "_width", Component.translatable("drippyloadingscreen.early_loading.context.common.width"), access.width());
        addIntegerInputEntry(sizeMenu, prefix + "_height", Component.translatable("drippyloadingscreen.early_loading.context.common.height"), access.height());

        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_offset", Component.translatable(keyBase + ".offset"), offsetMenu);
        addIntegerInputEntry(offsetMenu, prefix + "_offset_x", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_x"), access.offsetX());
        addIntegerInputEntry(offsetMenu, prefix + "_offset_y", Component.translatable("drippyloadingscreen.early_loading.context.common.offset_y"), access.offsetY());

        menu.addSeparatorEntry(prefix + "_separator_after_offset");

        ContextMenu colorsMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_colors", Component.translatable(keyBase + ".colors"), colorsMenu);
        addColorInputEntry(colorsMenu, prefix + "_frame_color", Component.translatable(keyBase + ".frame_color"), access.frameColor())
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".frame_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_low_usage_color", Component.translatable(keyBase + ".low_usage_color"), access.lowUsageColor())
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".low_usage_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_high_usage_color", Component.translatable(keyBase + ".high_usage_color"), access.highUsageColor())
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".high_usage_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_text_color", Component.translatable(keyBase + ".text_color"), access.textColor());

        menu.addSeparatorEntry(prefix + "_separator_after_colors");

        addStringInputEntry(menu, prefix + "_text", Component.translatable(keyBase + ".text"), access.text())
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".text.desc." + indicator.getKey())));
        ContextMenuUtils.addRangeSliderInputContextMenuEntryTo(menu, prefix + "_text_scale", Component.translatable(keyBase + ".text_scale"),
                        () -> (double) access.textScale().getValue(),
                        value -> applyOptionChange(() -> access.textScale().setValue(snapTextScale(value))),
                        true, access.textScale().getDefaultValue(), EarlyLoadingUsageIndicator.MIN_TEXT_SCALE, EarlyLoadingUsageIndicator.MAX_TEXT_SCALE,
                        value -> Component.translatable(keyBase + ".text_scale.slider_label", String.format(Locale.ROOT, "%.2f", snapTextScale(value))))
                .setStackable(false);

        menu.addSeparatorEntry(prefix + "_separator_after_text");

        menu.addValueCycleEntry(prefix + "_hide",
                CommonCycles.cycleEnabledDisabled("drippyloadingscreen.early_loading.context.common.hide_element", access.hidden().getValue())
                        .addCycleListener(value -> applyOptionChange(() -> access.hidden().setValue(value.getAsBoolean()))));

        menu.addSeparatorEntry(prefix + "_separator_before_restore_aspect");
        menu.addClickableEntry(prefix + "_restore_aspect", Component.translatable("drippyloadingscreen.early_loading.context.common.restore_aspect_ratio"),
                (ctx, entry) -> restoreUsageIndicatorAspect(indicator)).addIsActiveSupplier((contextMenu, contextMenuEntry) -> canRestoreUsageIndicatorAspect(indicator));
        return menu;

    }

    private static float snapTextScale(double value) {
        double snapped = Math.round(value / USAGE_INDICATOR_TEXT_SCALE_STEP) * USAGE_INDICATOR_TEXT_SCALE_STEP;
        return (float) Mth.clamp(snapped, EarlyLoadingUsageIndicator.MIN_TEXT_SCALE, EarlyLoadingUsageIndicator.MAX_TEXT_SCALE);
    }

    /**
     * Adds a color entry that works like FancyMenu's own color entries: clicking it opens the color picker, and its sub menu also allows
     * entering the color as HEX text and resetting it.
     */
    private ContextMenu.ClickableContextMenuEntry<?> addColorInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option) {
        ContextMenu colorMenu = new ContextMenu();
        colorMenu.addClickableEntry("input_via_color_picker", Component.translatable("fancymenu.context_menu.entries.color.input_via_color_picker"), (contextMenu, entry) -> {
            contextMenu.closeMenuChain();
            openColorPicker(label, option);
        }).setIcon(MaterialIcons.DROPPER_EYE);
        colorMenu.addClickableEntry("input_as_string", Component.translatable("fancymenu.context_menu.entries.color.input_as_string"), (contextMenu, entry) -> {
            contextMenu.closeMenuChain();
            TextInputWindowBody input = new TextInputWindowBody(null, value -> {
                if (value != null) {
                    applyOptionChange(() -> option.setValue(value.trim()));
                }
            });
            input.setTextValidator(body -> TextValidators.HEX_COLOR_TEXT_VALIDATOR.get(body.getText()));
            Dialogs.openGeneric(input, label, null, TextInputWindowBody.PIP_WINDOW_WIDTH, TextInputWindowBody.PIP_WINDOW_HEIGHT)
                    .getSecond().setIcon(MaterialIcons.TEXT_FIELDS);
            input.setText(option.getValue());
        }).setIcon(MaterialIcons.TEXT_FIELDS);
        colorMenu.addSeparatorEntry("separator_before_reset");
        colorMenu.addClickableEntry("reset_to_default", Component.translatable("fancymenu.common_components.reset"),
                        (contextMenu, entry) -> applyOptionChange(() -> option.setValue(option.getDefaultValue())))
                .setIcon(MaterialIcons.UNDO);
        colorMenu.addSeparatorEntry("separator_before_current_value_display");
        colorMenu.addClickableEntry("current_value_display", Component.empty(), (contextMenu, entry) -> {})
                .setLabelSupplier((contextMenu, entry) -> buildCurrentColorLabel(option.getValue()))
                .setClickSoundEnabled(false)
                .setChangeBackgroundColorOnHover(false)
                .setIcon(MaterialIcons.INFO);
        return menu.addEntry(ContextMenuUtils.createPrimaryActionSubMenuEntry(entryIdentifier, menu, label, colorMenu, "input_via_color_picker")
                .setIcon(MaterialIcons.PALETTE));
    }

    /**
     * Shows the current HEX value next to a swatch of the color itself.
     */
    private static Component buildCurrentColorLabel(@Nullable String hex) {
        DrawableColor color = (hex != null && !hex.isBlank()) ? DrawableColor.of(hex) : DrawableColor.EMPTY;
        Component value;
        if (hex == null || hex.isBlank() || color == DrawableColor.EMPTY) {
            value = Component.literal("---").setStyle(Style.EMPTY.withColor(UIBase.getUITheme().error_color.getColorInt()));
        } else {
            value = Component.literal("■ ").setStyle(Style.EMPTY.withColor(color.getColorInt() & 0xFFFFFF))
                    .append(Component.literal(hex).setStyle(Style.EMPTY.withColor(UIBase.getUITheme().success_color.getColorInt())));
        }
        return Component.translatable("fancymenu.context_menu.entries.choose_or_set.current", value);
    }

    /**
     * Opens FancyMenu's color picker. The picked color is only previewed while picking and gets saved once when the picker is done,
     * because every saved option change rewrites the whole options file.
     */
    private void openColorPicker(Component title, Options.Option<String> option) {
        String original = option.getValue();
        DrawableColor preset = (original != null && !original.isBlank()) ? DrawableColor.of(original) : DrawableColor.EMPTY;
        ColorPickerWindowBody picker = new ColorPickerWindowBody((preset != DrawableColor.EMPTY) ? preset : null,
                color -> {
                    if (color != null) {
                        this.colorPreview = new EarlyLoadingUsageIndicator.ColorPreview(option, color.getHex());
                        syncVisualOptionsFromConfig();
                    }
                },
                color -> {
                    this.colorPreview = null;
                    if (color != null) {
                        applyOptionChange(() -> option.setValue(color.getHex()));
                    } else {
                        syncVisualOptionsFromConfig();
                    }
                },
                color -> {
                    this.colorPreview = null;
                    syncVisualOptionsFromConfig();
                });
        PiPWindow window = new PiPWindow(title)
                .setScreen(picker)
                .setForceFancyMenuUiScale(true)
                .setMinSize(ColorPickerWindowBody.PIP_WINDOW_WIDTH, ColorPickerWindowBody.PIP_WINDOW_HEIGHT)
                .setSize(ColorPickerWindowBody.PIP_WINDOW_WIDTH, ColorPickerWindowBody.PIP_WINDOW_HEIGHT);
        PiPWindowHandler.INSTANCE.openWindowCentered(window, null);
    }

    private void addIntegerInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<Integer> option) {
        ContextMenuUtils.addIntegerInputContextMenuEntryTo(menu, entryIdentifier, label,
                        option::getValue,
                        value -> applyOptionChange(() -> option.setValue(value != null ? value : option.getDefaultValue())),
                        true, option.getDefaultValue(), null, null)
                .setStackable(false);
    }

    private ContextMenu.ClickableContextMenuEntry<?> addStringInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option) {
        return ContextMenuUtils.addInputContextMenuEntryTo(menu, entryIdentifier, label,
                        option::getValue,
                        value -> applyOptionChange(() -> option.setValue((value != null) ? value : option.getDefaultValue())),
                        true, option.getDefaultValue(), null, false, false, null, null)
                .setStackable(false);
    }

    private void addImageChooserEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option) {
        ResourceSupplier<ITexture> defaultSupplier = createRawImageSupplier(option.getDefaultValue());
        ContextMenuUtils.addGenericResourceChooserContextMenuEntryTo(menu, entryIdentifier,
                        () -> ResourceChooserWindowBody.image(PNG_APNG_FILE_FILTER, s -> {}),
                        ResourceSupplier::image,
                        defaultSupplier,
                        () -> createRawImageSupplier(option.getValue()),
                        supplier -> applyOptionChange(() -> option.setValue(normalizeResourceSource(supplier.getSourceWithoutPrefix()))),
                        label,
                        true,
                        PNG_APNG_FILE_TYPES,
                        PNG_APNG_FILE_FILTER,
                        false,
                        true,
                        true)
                .setStackable(false);
    }

    private static ResourceSupplier<ITexture> createRawImageSupplier(@Nullable String source) {
        if (source == null || source.isBlank()) {
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
        try {
            return ResourceSupplier.image(source);
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to build image supplier for {}", source, ex);
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
    }

    private void restoreLogoAspect(Options options) {
        TextureDimensions dims = resolveTextureDimensions(options.earlyLoadingLogoTexturePath.getValue());
        if (dims == null) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Cannot restore logo aspect ratio because the custom texture is unavailable.");
            return;
        }
        if (!restoreAspectRatioFromDimensions(options.earlyLoadingLogoWidth, options.earlyLoadingLogoHeight, 1, 1, dims)) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to compute aspect ratio for the logo texture.");
        }
    }

    private void restoreProgressAspect(Options options) {
        TextureDimensions dims = resolveTextureDimensions(options.earlyLoadingBarBackgroundTexturePath.getValue());
        if (dims == null) {
            dims = resolveTextureDimensions(options.earlyLoadingBarProgressTexturePath.getValue());
        }
        if (dims == null) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Cannot restore progress bar aspect ratio because no custom bar texture is available.");
            return;
        }
        if (!restoreAspectRatioFromDimensions(options.earlyLoadingBarWidth, options.earlyLoadingBarHeight, 32, 6, dims)) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to compute aspect ratio for the progress bar texture.");
        }
    }

    private void restoreWatermarkAspect(WatermarkAnchor anchor) {
        Options options = DrippyLoadingScreen.getOptions();
        WatermarkOptionAccess access = resolveWatermarkOptions(options, anchor);
        TextureDimensions dims = resolveTextureDimensions(access.texturePath().getValue());
        if (dims == null) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Cannot restore aspect ratio for {} watermark because the texture is unavailable.", anchor);
            return;
        }
        if (!restoreAspectRatioFromDimensions(access.width(), access.height(), 1, 1, dims)) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to compute aspect ratio for {} watermark texture.", anchor);
        }
    }

    private void restoreUsageIndicatorAspect(EarlyLoadingUsageIndicator indicator) {
        EarlyLoadingUsageIndicator.OptionAccess access = indicator.options(DrippyLoadingScreen.getOptions());
        TextureDimensions dims = resolveTextureDimensions(access.backgroundTexturePath().getValue());
        if (dims == null) {
            dims = resolveTextureDimensions(access.fillTexturePath().getValue());
        }
        if (dims == null) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Cannot restore aspect ratio for the {} usage indicator because no custom bar texture is available.", indicator.getKey());
            return;
        }
        if (!restoreAspectRatioFromDimensions(access.width(), access.height(), EarlyLoadingUsageIndicator.MIN_WIDTH, EarlyLoadingUsageIndicator.MIN_HEIGHT, dims)) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to compute aspect ratio for the {} usage indicator texture.", indicator.getKey());
        }
    }

    private boolean restoreAspectRatioFromDimensions(Options.Option<Integer> widthOption, Options.Option<Integer> heightOption, int minWidth, int minHeight, TextureDimensions dims) {
        AspectSize target = calculateAspectSize(widthOption.getValue(), heightOption.getValue(), dims.width(), dims.height(), minWidth, minHeight);
        if (target == null) {
            return false;
        }
        applyOptionChange(() -> {
            widthOption.setValue(target.width());
            heightOption.setValue(target.height());
        });
        return true;
    }

    private boolean hasCustomLogo(Options options) {
        return hasCustomTexture(options.earlyLoadingLogoTexturePath.getValue());
    }

    private boolean canRestoreProgressAspect(Options options) {
        return hasCustomTexture(options.earlyLoadingBarBackgroundTexturePath.getValue())
                || hasCustomTexture(options.earlyLoadingBarProgressTexturePath.getValue());
    }

    private boolean canRestoreUsageIndicatorAspect(EarlyLoadingUsageIndicator indicator) {
        EarlyLoadingUsageIndicator.OptionAccess access = indicator.options(DrippyLoadingScreen.getOptions());
        return hasCustomTexture(access.backgroundTexturePath().getValue()) || hasCustomTexture(access.fillTexturePath().getValue());
    }

    private boolean hasCustomWatermarkTexture(WatermarkAnchor anchor) {
        Options options = DrippyLoadingScreen.getOptions();
        WatermarkOptionAccess access = resolveWatermarkOptions(options, anchor);
        return hasCustomTexture(access.texturePath().getValue());
    }

    private boolean hasCustomTexture(@Nullable String source) {
        return sanitizeTextureValue(source) != null;
    }

    @Nullable
    private TextureDimensions resolveTextureDimensions(@Nullable String source) {
        String sanitized = sanitizeTextureValue(source);
        if (sanitized == null) {
            return null;
        }
        ResourceSupplier<ITexture> supplier = createRawImageSupplier(sanitized);
        ITexture texture = supplier.get();
        DrippyUtils.waitForTexture(texture);
        if (texture == null || !texture.isReady()) {
            return null;
        }
        int width = Math.max(1, texture.getWidth());
        int height = Math.max(1, texture.getHeight());
        return new TextureDimensions(width, height);
    }

    @Nullable
    private AspectSize calculateAspectSize(int configuredWidth, int configuredHeight, int textureWidth, int textureHeight,
                                           int minWidth, int minHeight) {
        if (textureWidth <= 0 || textureHeight <= 0) {
            return null;
        }
        float aspect = textureWidth / (float) textureHeight;
        if (!Float.isFinite(aspect) || aspect <= 0.0f) {
            return null;
        }
        int resolvedWidth = configuredWidth > 0 ? configuredWidth : textureWidth;
        int resolvedHeight = configuredHeight > 0 ? configuredHeight : textureHeight;
        if (configuredWidth <= 0 && configuredHeight <= 0) {
            return adjustWidthToAspect(aspect, minWidth, minHeight, resolvedHeight);
        }
        resolvedWidth = Math.max(minWidth, resolvedWidth);
        resolvedHeight = Math.max(minHeight, resolvedHeight);
        AspectSize widthLocked = adjustWidthToAspect(aspect, minWidth, minHeight, resolvedHeight);
        AspectSize heightLocked = adjustHeightToAspect(aspect, minWidth, minHeight, resolvedWidth);
        if (configuredWidth <= 0) {
            return widthLocked;
        }
        if (configuredHeight <= 0) {
            return heightLocked;
        }
        long widthCost = aspectFitCost(widthLocked, resolvedWidth, resolvedHeight);
        long heightCost = aspectFitCost(heightLocked, resolvedWidth, resolvedHeight);
        return (widthCost <= heightCost) ? widthLocked : heightLocked;
    }

    private AspectSize adjustWidthToAspect(float aspect, int minWidth, int minHeight, int baseHeight) {
        int height = Math.max(minHeight, baseHeight);
        int width = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
        if (aspect > 0.0f) {
            int recomputedHeight = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
            if (recomputedHeight != height) {
                height = recomputedHeight;
                width = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
            }
        }
        return new AspectSize(width, height);
    }

    private AspectSize adjustHeightToAspect(float aspect, int minWidth, int minHeight, int baseWidth) {
        int width = Math.max(minWidth, baseWidth);
        int height = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
        if (aspect > 0.0f) {
            int recomputedWidth = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
            if (recomputedWidth != width) {
                width = recomputedWidth;
                height = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
            }
        }
        return new AspectSize(width, height);
    }

    private long aspectFitCost(AspectSize candidate, int referenceWidth, int referenceHeight) {
        long widthDiff = Math.abs((long) candidate.width() - referenceWidth);
        long heightDiff = Math.abs((long) candidate.height() - referenceHeight);
        return widthDiff + heightDiff;
    }

    private void applyOptionChange(Runnable task) {
        task.run();
        syncVisualOptionsFromConfig();
    }

    private void syncVisualOptionsFromConfig() {
        Options options = DrippyLoadingScreen.getOptions();
        EarlyLoadingVisualOptions latest = EarlyLoadingVisualOptions.from(options, this.colorPreview);
        if (!latest.equals(this.visualOptions)) {
            this.visualOptions = latest;
            this.textureSuppliers = new TextureSuppliers(latest);
            this.baseWidth = resolveReferenceWidth();
            this.baseHeight = resolveReferenceHeight();
        }
    }

    private WatermarkOptionAccess resolveWatermarkOptions(Options options, WatermarkAnchor anchor) {
        return switch (anchor) {
            case TOP_LEFT -> new WatermarkOptionAccess(
                    options.earlyLoadingTopLeftWatermarkTexturePath,
                    options.earlyLoadingTopLeftWatermarkTextureWidth,
                    options.earlyLoadingTopLeftWatermarkTextureHeight,
                    options.earlyLoadingTopLeftWatermarkTexturePositionOffsetX,
                    options.earlyLoadingTopLeftWatermarkTexturePositionOffsetY
            );
            case TOP_RIGHT -> new WatermarkOptionAccess(
                    options.earlyLoadingTopRightWatermarkTexturePath,
                    options.earlyLoadingTopRightWatermarkTextureWidth,
                    options.earlyLoadingTopRightWatermarkTextureHeight,
                    options.earlyLoadingTopRightWatermarkTexturePositionOffsetX,
                    options.earlyLoadingTopRightWatermarkTexturePositionOffsetY
            );
            case BOTTOM_LEFT -> new WatermarkOptionAccess(
                    options.earlyLoadingBottomLeftWatermarkTexturePath,
                    options.earlyLoadingBottomLeftWatermarkTextureWidth,
                    options.earlyLoadingBottomLeftWatermarkTextureHeight,
                    options.earlyLoadingBottomLeftWatermarkTexturePositionOffsetX,
                    options.earlyLoadingBottomLeftWatermarkTexturePositionOffsetY
            );
            case BOTTOM_RIGHT -> new WatermarkOptionAccess(
                    options.earlyLoadingBottomRightWatermarkTexturePath,
                    options.earlyLoadingBottomRightWatermarkTextureWidth,
                    options.earlyLoadingBottomRightWatermarkTextureHeight,
                    options.earlyLoadingBottomRightWatermarkTexturePositionOffsetX,
                    options.earlyLoadingBottomRightWatermarkTexturePositionOffsetY
            );
        };
    }

    private static String normalizeResourceSource(@Nullable String source) {
        if (source == null) {
            return "";
        }
        String trimmed = source.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed;
    }

    private boolean openContextMenuAt(double mouseX, double mouseY) {
        EarlyLoadingUsageIndicator hoveredIndicator = hitTestUsageIndicator(mouseX, mouseY);
        if (hoveredIndicator != null) {
            setSelectedElement(SelectableElement.fromUsageIndicator(hoveredIndicator));
            return openContextMenu(this.usageIndicatorContextMenus.get(hoveredIndicator));
        }
        if (this.progressBarBounds != null && this.progressBarBounds.contains(mouseX, mouseY)) {
            setSelectedElement(SelectableElement.PROGRESS_BAR);
            return openContextMenu(this.progressBarContextMenu);
        }
        if (this.logoBounds != null && this.logoBounds.contains(mouseX, mouseY)) {
            setSelectedElement(SelectableElement.LOGO);
            return openContextMenu(this.logoContextMenu);
        }
        for (WatermarkAnchor anchor : WatermarkAnchor.values()) {
            ElementBounds bounds = this.watermarkBounds.get(anchor);
            if (bounds != null && bounds.contains(mouseX, mouseY)) {
                setSelectedElement(SelectableElement.fromAnchor(anchor));
                return openContextMenu(this.watermarkContextMenus.get(anchor));
            }
        }
        if (this.backgroundBounds == null) {
            this.backgroundBounds = new ElementBounds(0.0f, 0.0f, this.width, this.height);
        }
        if (this.backgroundBounds.contains(mouseX, mouseY)) {
            setSelectedElement(null);
            return openContextMenu(this.backgroundContextMenu);
        }
        return false;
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

    private LogoTexture resolveLogoTexture() {
        TextureInfo custom = fetchTexture(this.textureSuppliers.logo());
        if (custom.isValid()) {
            return new LogoTexture(custom, false);
        }
        TextureInfo bundled = fetchTexture(MOJANG_LOGO_SUPPLIER);
        boolean hasBundled = bundled.isValid();
        return new LogoTexture(bundled, hasBundled);
    }

    private TextureInfo fetchTexture(@Nullable ResourceSupplier<ITexture> supplier) {
        if (supplier == null) {
            return TextureInfo.EMPTY;
        }
        ITexture texture = supplier.get();
        DrippyUtils.waitForTexture(texture);
        if (texture == null || !texture.isReady()) {
            return TextureInfo.EMPTY;
        }
        Identifier location = texture.getResourceLocation();
        if (location == null) {
            return TextureInfo.EMPTY;
        }
        return new TextureInfo(location, Math.max(1, texture.getWidth()), Math.max(1, texture.getHeight()));
    }

    private void updateProgressMetrics() {
        long now = Util.getNanos();
        if (this.lastProgressSampleNanos == 0L) {
            this.lastProgressSampleNanos = now;
            return;
        }
        float deltaSeconds = (now - this.lastProgressSampleNanos) / 1_000_000_000f;
        this.lastProgressSampleNanos = now;
        this.simulationStateTimer += deltaSeconds;
        if (this.simulationDeterminate && this.simulationStateTimer >= 8.0f) {
            this.simulationDeterminate = false;
            this.simulationStateTimer = 0.0f;
            this.indeterminateOffset = 0.0f;
        } else if (!this.simulationDeterminate && this.simulationStateTimer >= 3.0f) {
            this.simulationDeterminate = true;
            this.simulationStateTimer = 0.0f;
            this.simulationProgress = 0.0f;
        }

        if (this.simulationDeterminate) {
            this.progressIndeterminate = false;
            this.simulationProgress = (this.simulationProgress + deltaSeconds * 0.18f) % 1.05f;
            float target = Mth.clamp(this.simulationProgress, 0.0f, 1.0f);
            float lerpFactor = Math.min(1.0f, deltaSeconds * 6.0f);
            this.displayedProgress += (target - this.displayedProgress) * lerpFactor;
            this.indeterminateOffset = 0.0f;
        } else {
            this.progressIndeterminate = true;
            this.indeterminateOffset = (this.indeterminateOffset + deltaSeconds * 0.4f) % 1.0f;
            this.displayedProgress = 0.0f;
        }
    }

    private float computeUiScale(RenderMetrics metrics) {
        float baseW = Math.max(1.0f, this.baseWidth);
        float baseH = Math.max(1.0f, this.baseHeight);
        float scaleX = metrics.absoluteWidth() / baseW;
        float scaleY = metrics.absoluteHeight() / baseH;
        float scale = Math.min(scaleX, scaleY);
        return Math.max(0.1f, scale);
    }

    private static ColorScheme resolveColorScheme() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean dark = minecraft.options.darkMojangStudiosBackground().get();
        return dark ? ColorScheme.dark() : ColorScheme.red();
    }

    private static String sanitizeTextureValue(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (String placeholder : PLACEHOLDER_TEXTURE_VALUES) {
            if (placeholder.equalsIgnoreCase(trimmed)) {
                return null;
            }
        }
        return trimmed;
    }

    @Nullable
    private static ResourceSupplier<ITexture> createSupplier(@Nullable String source) {
        String sanitized = sanitizeTextureValue(source);
        if (sanitized == null) {
            return null;
        }
        try {
            return ResourceSupplier.image(sanitized);
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to create texture supplier for {}", sanitized, ex);
            return null;
        }
    }

    private static ResourceSupplier<ITexture> createBundledSupplier(Identifier location) {
        try {
            ResourceSource source = ResourceSource.of(location.toString(), ResourceSourceType.LOCATION);
            return ResourceSupplier.image(source.getSourceWithPrefix());
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to create bundled texture supplier for {}", location, ex);
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
    }

    private static float computeLoggerFade(int ageMillis, int reverseIndex) {
        float fade = (4000.0f - ageMillis - (reverseIndex - 4) * 1000.0f) / 5000.0f;
        return Mth.clamp(fade, 0.0f, 1.0f);
    }

    private float resolveReferenceWidth() {
        if (this.visualOptions.windowWidthOverride() > 0) {
            return this.visualOptions.windowWidthOverride();
        }
        StoredReferenceSize referenceSize = getCachedReferenceSize();
        if (referenceSize != null && referenceSize.width() > 0) {
            return referenceSize.width();
        }
        int configured = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH);
        return configured > 0 ? configured : DEFAULT_REFERENCE_WIDTH;
    }

    private float resolveReferenceHeight() {
        if (this.visualOptions.windowHeightOverride() > 0) {
            return this.visualOptions.windowHeightOverride();
        }
        StoredReferenceSize referenceSize = getCachedReferenceSize();
        if (referenceSize != null && referenceSize.height() > 0) {
            return referenceSize.height();
        }
        int configured = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT);
        return configured > 0 ? configured : DEFAULT_REFERENCE_HEIGHT;
    }

    @Nullable
    private StoredReferenceSize getCachedReferenceSize() {
        if (!this.referenceSizeLoaded) {
            this.referenceSizeLoaded = true;
            this.cachedReferenceSize = loadReferenceSizeFromDisk();
        }
        return this.cachedReferenceSize;
    }

    @Nullable
    private StoredReferenceSize loadReferenceSizeFromDisk() {
        Path configDir = DrippyLoadingScreen.MOD_DIR.toPath();
        Path file = configDir.resolve(REFERENCE_SIZE_FILE);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        } catch (IOException ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read early-window reference size from {}", file, ex);
            return null;
        }
        int width = parseInt(props.getProperty("width"));
        int height = parseInt(props.getProperty("height"));
        long timestamp = parseLong(props.getProperty("timestamp"));
        if (width <= 0 || height <= 0) {
            return null;
        }
        return new StoredReferenceSize(width, height, timestamp);
    }

    private static int parseInt(@Nullable String raw) {
        if (raw == null) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static long parseLong(@Nullable String raw) {
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static String sanitizeLogMessage(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(LOGGER_MAX_MESSAGE_LENGTH, trimmed.length()));
        boolean truncated = false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (builder.length() >= LOGGER_MAX_MESSAGE_LENGTH) {
                truncated = true;
                break;
            }
            char ch = trimmed.charAt(i);
            if (ch == '\r' || ch == '\n') {
                if (builder.isEmpty() || builder.charAt(builder.length() - 1) == ' ') {
                    continue;
                }
                builder.append(' ');
                continue;
            }
            if (ch < 32 || ch > 126) {
                builder.append('?');
            } else {
                builder.append(ch);
            }
        }
        if (truncated && LOGGER_MAX_MESSAGE_LENGTH > 3) {
            builder.setLength(LOGGER_MAX_MESSAGE_LENGTH - 3);
            builder.append("...");
        }
        return builder.toString();
    }

    private static int toArgb(Color color, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0f), 0, 255);
        int r = Mth.clamp(Math.round(color.r() * 255.0f), 0, 255);
        int g = Mth.clamp(Math.round(color.g() * 255.0f), 0, 255);
        int b = Mth.clamp(Math.round(color.b() * 255.0f), 0, 255);
        return ARGB.color(a, r, g, b);
    }

    private RenderMetrics captureRenderMetrics() {
        Minecraft minecraft = Minecraft.getInstance();
        float guiFactor = Math.max(UIBase.calculateFixedRenderScale(1.0f), 1.0f / Math.max(1.0f, (float)minecraft.getWindow().getGuiScale()));
        float absoluteWidth = Math.max(1.0f, minecraft.getWindow().getWidth());
        float absoluteHeight = Math.max(1.0f, minecraft.getWindow().getHeight());
        return new RenderMetrics(absoluteWidth, absoluteHeight, guiFactor);
    }

    private enum WatermarkAnchor {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT
    }

    private enum SelectableElement {
        LOGO(null, null),
        PROGRESS_BAR(null, null),
        WATERMARK_TOP_LEFT(WatermarkAnchor.TOP_LEFT, null),
        WATERMARK_TOP_RIGHT(WatermarkAnchor.TOP_RIGHT, null),
        WATERMARK_BOTTOM_LEFT(WatermarkAnchor.BOTTOM_LEFT, null),
        WATERMARK_BOTTOM_RIGHT(WatermarkAnchor.BOTTOM_RIGHT, null),
        CPU_INDICATOR(null, EarlyLoadingUsageIndicator.CPU),
        MEMORY_INDICATOR(null, EarlyLoadingUsageIndicator.MEMORY);

        @Nullable
        private final WatermarkAnchor watermarkAnchor;
        @Nullable
        private final EarlyLoadingUsageIndicator usageIndicator;

        SelectableElement(@Nullable WatermarkAnchor watermarkAnchor, @Nullable EarlyLoadingUsageIndicator usageIndicator) {
            this.watermarkAnchor = watermarkAnchor;
            this.usageIndicator = usageIndicator;
        }

        @Nullable
        private WatermarkAnchor watermarkAnchor() {
            return this.watermarkAnchor;
        }

        @Nullable
        private EarlyLoadingUsageIndicator usageIndicator() {
            return this.usageIndicator;
        }

        private static SelectableElement fromAnchor(WatermarkAnchor anchor) {
            return switch (anchor) {
                case TOP_LEFT -> WATERMARK_TOP_LEFT;
                case TOP_RIGHT -> WATERMARK_TOP_RIGHT;
                case BOTTOM_LEFT -> WATERMARK_BOTTOM_LEFT;
                case BOTTOM_RIGHT -> WATERMARK_BOTTOM_RIGHT;
            };
        }

        private static SelectableElement fromUsageIndicator(EarlyLoadingUsageIndicator indicator) {
            return switch (indicator) {
                case CPU -> CPU_INDICATOR;
                case MEMORY -> MEMORY_INDICATOR;
            };
        }
    }

    private record RenderMetrics(float absoluteWidth, float absoluteHeight, float guiScaleFactor) {
        private float toGui(float absolute) {
            return absolute * this.guiScaleFactor;
        }
    }

    private record ElementBounds(float x, float y, float width, float height) {
        private boolean contains(double px, double py) {
            return px >= this.x && px <= this.x + this.width && py >= this.y && py <= this.y + this.height;
        }
    }

    private record GridPalette(int centerColor, int normalColor) {}

    private record ElementGeometry(ElementBounds bounds, float absoluteX, float absoluteY, float width, float height) {}

    private record RectBounds(float left, float top, float right, float bottom) {}

    private record AspectSize(int width, int height) {}

    private record TextureDimensions(int width, int height) {}

    private record ResizeSession(SelectableElement element, ResizeHandle handle, float initialLeft, float initialTop,
                                 float initialRight, float initialBottom, float initialWidth, float initialHeight) {}

    private record MoveSession(SelectableElement element, float grabOffsetX, float grabOffsetY, float width, float height) {}

    private record PendingMove(SelectableElement element, float initialMouseX, float initialMouseY, float grabOffsetX, float grabOffsetY,
                               float width, float height) {}

    private record ProgressFrameMetrics(float borderThickness, float horizontalInset, float verticalInset) {}

    private record TextureInfo(@Nullable Identifier location, int width, int height) {
        private static final TextureInfo EMPTY = new TextureInfo(null, 0, 0);

        private boolean isValid() {
            return this.location != null && this.width > 0 && this.height > 0;
        }
    }

    private record LogoTexture(TextureInfo texture, boolean useBundledLayout) {}

    private record LoggerLine(String text, float alpha) {}

    private record IndicatorText(UsageSnapshot snapshot, String template, String text) {}

    private record DebugLoggerMessage(String text, long createdAtNanos) {}

    private record Color(float r, float g, float b) {
        private Color withBrightness(float factor) {
            return new Color(Math.min(1.0f, r * factor), Math.min(1.0f, g * factor), Math.min(1.0f, b * factor));
        }
    }

    private record ColorScheme(Color background, Color foreground) {
        private static ColorScheme red() {
            return new ColorScheme(new Color(239.0f / 255.0f, 50.0f / 255.0f, 61.0f / 255.0f), new Color(1.0f, 1.0f, 1.0f));
        }

        private static ColorScheme dark() {
            return new ColorScheme(new Color(0.0f, 0.0f, 0.0f), new Color(1.0f, 1.0f, 1.0f));
        }
    }

    private record StoredReferenceSize(int width, int height, long timestampMillis) {}

    private record WatermarkOptionAccess(
            Options.Option<String> texturePath,
            Options.Option<Integer> width,
            Options.Option<Integer> height,
            Options.Option<Integer> offsetX,
            Options.Option<Integer> offsetY
    ) {}

    private enum ResizeHandle {
        TOP_LEFT(true, true, false, false),
        TOP_RIGHT(false, true, true, false),
        BOTTOM_LEFT(true, false, false, true),
        BOTTOM_RIGHT(false, false, true, true),
        TOP(false, true, false, false),
        RIGHT(false, false, true, false),
        BOTTOM(false, false, false, true),
        LEFT(true, false, false, false);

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
    }

    private record EarlyLoadingVisualOptions(
            String backgroundTexturePath,
            boolean backgroundPreserveAspectRatio,
            String logoTexturePath,
            int logoWidth,
            int logoHeight,
            int logoOffsetX,
            int logoOffsetY,
            String barBackgroundTexturePath,
            String barProgressTexturePath,
            int barWidth,
            int barHeight,
            int barOffsetX,
            int barOffsetY,
            int windowWidthOverride,
            int windowHeightOverride,
            boolean hideLogo,
            boolean hideBar,
            boolean hideLogger,
            String topLeftTexturePath,
            int topLeftWidth,
            int topLeftHeight,
            int topLeftOffsetX,
            int topLeftOffsetY,
            String topRightTexturePath,
            int topRightWidth,
            int topRightHeight,
            int topRightOffsetX,
            int topRightOffsetY,
            String bottomLeftTexturePath,
            int bottomLeftWidth,
            int bottomLeftHeight,
            int bottomLeftOffsetX,
            int bottomLeftOffsetY,
            String bottomRightTexturePath,
            int bottomRightWidth,
            int bottomRightHeight,
            int bottomRightOffsetX,
            int bottomRightOffsetY,
            EarlyLoadingUsageIndicator.Settings cpuIndicator,
            EarlyLoadingUsageIndicator.Settings memoryIndicator
    ) {
        private EarlyLoadingUsageIndicator.Settings usageIndicator(EarlyLoadingUsageIndicator indicator) {
            return switch (indicator) {
                case CPU -> this.cpuIndicator;
                case MEMORY -> this.memoryIndicator;
            };
        }

        private static EarlyLoadingVisualOptions from(Options options, @Nullable EarlyLoadingUsageIndicator.ColorPreview colorPreview) {
            return new EarlyLoadingVisualOptions(
                    options.earlyLoadingBackgroundTexturePath.getValue(),
                    options.earlyLoadingBackgroundPreserveAspectRatio.getValue(),
                    options.earlyLoadingLogoTexturePath.getValue(),
                    options.earlyLoadingLogoWidth.getValue(),
                    options.earlyLoadingLogoHeight.getValue(),
                    options.earlyLoadingLogoPositionOffsetX.getValue(),
                    options.earlyLoadingLogoPositionOffsetY.getValue(),
                    options.earlyLoadingBarBackgroundTexturePath.getValue(),
                    options.earlyLoadingBarProgressTexturePath.getValue(),
                    options.earlyLoadingBarWidth.getValue(),
                    options.earlyLoadingBarHeight.getValue(),
                    options.earlyLoadingBarPositionOffsetX.getValue(),
                    options.earlyLoadingBarPositionOffsetY.getValue(),
                    options.earlyLoadingWindowWidth.getValue(),
                    options.earlyLoadingWindowHeight.getValue(),
                    options.earlyLoadingHideLogo.getValue(),
                    options.earlyLoadingHideBar.getValue(),
                    options.earlyLoadingHideLogger.getValue(),
                    options.earlyLoadingTopLeftWatermarkTexturePath.getValue(),
                    options.earlyLoadingTopLeftWatermarkTextureWidth.getValue(),
                    options.earlyLoadingTopLeftWatermarkTextureHeight.getValue(),
                    options.earlyLoadingTopLeftWatermarkTexturePositionOffsetX.getValue(),
                    options.earlyLoadingTopLeftWatermarkTexturePositionOffsetY.getValue(),
                    options.earlyLoadingTopRightWatermarkTexturePath.getValue(),
                    options.earlyLoadingTopRightWatermarkTextureWidth.getValue(),
                    options.earlyLoadingTopRightWatermarkTextureHeight.getValue(),
                    options.earlyLoadingTopRightWatermarkTexturePositionOffsetX.getValue(),
                    options.earlyLoadingTopRightWatermarkTexturePositionOffsetY.getValue(),
                    options.earlyLoadingBottomLeftWatermarkTexturePath.getValue(),
                    options.earlyLoadingBottomLeftWatermarkTextureWidth.getValue(),
                    options.earlyLoadingBottomLeftWatermarkTextureHeight.getValue(),
                    options.earlyLoadingBottomLeftWatermarkTexturePositionOffsetX.getValue(),
                    options.earlyLoadingBottomLeftWatermarkTexturePositionOffsetY.getValue(),
                    options.earlyLoadingBottomRightWatermarkTexturePath.getValue(),
                    options.earlyLoadingBottomRightWatermarkTextureWidth.getValue(),
                    options.earlyLoadingBottomRightWatermarkTextureHeight.getValue(),
                    options.earlyLoadingBottomRightWatermarkTexturePositionOffsetX.getValue(),
                    options.earlyLoadingBottomRightWatermarkTexturePositionOffsetY.getValue(),
                    EarlyLoadingUsageIndicator.CPU.options(options).read(colorPreview),
                    EarlyLoadingUsageIndicator.MEMORY.options(options).read(colorPreview)
            );
        }
    }

    private record TextureSuppliers(
            @Nullable ResourceSupplier<ITexture> background,
            @Nullable ResourceSupplier<ITexture> logo,
            @Nullable ResourceSupplier<ITexture> barBackground,
            @Nullable ResourceSupplier<ITexture> barProgress,
            @Nullable ResourceSupplier<ITexture> topLeft,
            @Nullable ResourceSupplier<ITexture> topRight,
            @Nullable ResourceSupplier<ITexture> bottomLeft,
            @Nullable ResourceSupplier<ITexture> bottomRight,
            @Nullable ResourceSupplier<ITexture> cpuIndicatorBackground,
            @Nullable ResourceSupplier<ITexture> cpuIndicatorFill,
            @Nullable ResourceSupplier<ITexture> memoryIndicatorBackground,
            @Nullable ResourceSupplier<ITexture> memoryIndicatorFill
    ) {
        private TextureSuppliers(EarlyLoadingVisualOptions options) {
            this(
                    createSupplier(options.backgroundTexturePath()),
                    createSupplier(options.logoTexturePath()),
                    createSupplier(options.barBackgroundTexturePath()),
                    createSupplier(options.barProgressTexturePath()),
                    createSupplier(options.topLeftTexturePath()),
                    createSupplier(options.topRightTexturePath()),
                    createSupplier(options.bottomLeftTexturePath()),
                    createSupplier(options.bottomRightTexturePath()),
                    createSupplier(options.cpuIndicator().backgroundTexturePath()),
                    createSupplier(options.cpuIndicator().fillTexturePath()),
                    createSupplier(options.memoryIndicator().backgroundTexturePath()),
                    createSupplier(options.memoryIndicator().fillTexturePath())
            );
        }

        @Nullable
        private ResourceSupplier<ITexture> usageIndicatorBackground(EarlyLoadingUsageIndicator indicator) {
            return switch (indicator) {
                case CPU -> this.cpuIndicatorBackground;
                case MEMORY -> this.memoryIndicatorBackground;
            };
        }

        @Nullable
        private ResourceSupplier<ITexture> usageIndicatorFill(EarlyLoadingUsageIndicator indicator) {
            return switch (indicator) {
                case CPU -> this.cpuIndicatorFill;
                case MEMORY -> this.memoryIndicatorFill;
            };
        }
    }

}
