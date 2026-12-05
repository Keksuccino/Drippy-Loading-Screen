package de.keksuccino.drippyloadingscreen.earlyshared.render;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingMath;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.EnumMap;

/**
 * Where every element of the early window goes, in canvas units. The early window and the editor preview both use this layout, so the preview
 * always matches the real early window.<br><br>
 *
 * Offsets and sizes of the options scale with the UI scale, which is the window size relative to the reference size the layout got made for.
 * The placement methods turn an element rectangle back into option values, for moving and resizing elements in the editor.
 */
public final class EarlyLoadingLayout {

    /** The logo is anchored at this fraction of the window height. */
    static final float LOGO_BASELINE = 0.35f;
    static final float BAR_SPACING_BELOW_LOGO = 32.0f;
    static final float BAR_SPACING_WITHOUT_LOGO = 20.0f;
    static final float BAR_MIN_EDGE_DISTANCE = 10.0f;
    /** Base size of texts. STB Easy Font is very small, so it needs to get scaled up a bit. */
    static final float TEXT_BASE_SCALE = 1.35f;
    static final float TEXT_MIN_UI_SCALE = 0.75f;
    static final float TEXT_SPACING = 3.0f;
    static final float LOGGER_LINE_HEIGHT = 12.0f;
    static final float LOGGER_MARGIN = 10.0f;
    static final int LOGGER_MAX_VISIBLE_LINES = 6;
    /** Size of watermarks without an image and without a configured size, so the editor can still show them. */
    static final int WATERMARK_PLACEHOLDER_SIZE = 128;

    private final EarlyLoadingOptions options;
    private final float width;
    private final float height;
    private final float uiScale;
    private final float pixelScale;
    @Nullable
    private final Rect background;
    private final Rect logo;
    private final boolean logoShown;
    private final Rect bar;
    private final float barDefaultY;
    private final EnumMap<WatermarkCorner, Rect> watermarks = new EnumMap<>(WatermarkCorner.class);
    private final EnumMap<UsageIndicatorType, Rect> usageIndicators = new EnumMap<>(UsageIndicatorType.class);
    private final float textScale;
    private final float loggerTextScale;
    private final float loggerLineHeight;
    private final float loggerX;
    private final float loggerBottom;
    // Text bounds depend on the font, so the renderer fills them in while drawing
    @Nullable
    Rect barText;
    final EnumMap<UsageIndicatorType, Rect> usageIndicatorTexts = new EnumMap<>(UsageIndicatorType.class);
    @Nullable
    Rect logger;

    EarlyLoadingLayout(@NotNull EarlyLoadingOptions options, @NotNull Viewport viewport, @NotNull EarlyLoadingTextures<?> textures) {
        this.options = options;
        this.width = Math.max(1.0f, viewport.width());
        this.height = Math.max(1.0f, viewport.height());
        this.uiScale = viewport.uiScale();
        this.pixelScale = viewport.pixelScale();
        this.textScale = TEXT_BASE_SCALE * Math.max(TEXT_MIN_UI_SCALE, this.uiScale);
        this.background = computeBackground(textures.background());

        EarlyLoadingOptions.ImageOptions logoOptions = options.logo();
        EarlyLoadingCanvas.Texture logoTexture = textures.logo();
        this.logo = computeLogo(logoOptions, logoTexture);
        this.logoShown = !logoOptions.hidden() && (logoTexture != null);
        // Without a visible logo, the bar is placed relative to the center of the window, shifted by the logo offset
        float logoBottom = this.logoShown ? this.logo.bottom() : this.height / 2.0f + logoOptions.offsetY() * this.uiScale;
        this.barDefaultY = (logoBottom > 0.0f) ? logoBottom + BAR_SPACING_BELOW_LOGO * this.uiScale : this.height / 2.0f + BAR_SPACING_WITHOUT_LOGO * this.uiScale;
        this.bar = computeBar(options.bar());

        for (WatermarkCorner corner : WatermarkCorner.values()) {
            this.watermarks.put(corner, computeWatermark(corner, options.watermark(corner), textures.watermark(corner)));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingOptions.UsageIndicatorOptions indicator = options.usageIndicator(type);
            float indicatorWidth = Math.max(1.0f, indicator.width() * this.uiScale);
            float indicatorHeight = Math.max(1.0f, indicator.height() * this.uiScale);
            // Indicators are anchored at the top center of the window
            this.usageIndicators.put(type, new Rect((this.width - indicatorWidth) / 2.0f + indicator.offsetX() * this.uiScale, indicator.offsetY() * this.uiScale, indicatorWidth, indicatorHeight));
        }

        this.loggerTextScale = this.textScale;
        this.loggerLineHeight = LOGGER_LINE_HEIGHT * this.loggerTextScale;
        float loggerMargin = LOGGER_MARGIN * this.loggerTextScale;
        // The logger is anchored at the bottom left corner of the window and grows upwards
        this.loggerX = loggerMargin + options.logger().offsetX() * this.uiScale;
        this.loggerBottom = this.height - loggerMargin + options.logger().offsetY() * this.uiScale;
    }

    @Nullable
    private Rect computeBackground(@Nullable EarlyLoadingCanvas.Texture texture) {
        if (texture == null) {
            return null;
        }
        if (!this.options.backgroundPreserveAspectRatio() || texture.width() <= 0 || texture.height() <= 0) {
            return new Rect(0.0f, 0.0f, this.width, this.height);
        }
        // Covers the whole window and crops what doesn't fit
        float textureRatio = (float) texture.width() / texture.height();
        if (this.width / this.height > textureRatio) {
            float drawHeight = this.width / textureRatio;
            return new Rect(0.0f, (this.height - drawHeight) / 2.0f, this.width, drawHeight);
        }
        float drawWidth = this.height * textureRatio;
        return new Rect((this.width - drawWidth) / 2.0f, 0.0f, drawWidth, this.height);
    }

    private Rect computeLogo(EarlyLoadingOptions.ImageOptions logo, @Nullable EarlyLoadingCanvas.Texture texture) {
        float baseWidth = (logo.width() > 0) ? logo.width() : ((texture != null) ? texture.width() : 0);
        float baseHeight = (logo.height() > 0) ? logo.height() : ((texture != null) ? texture.height() : 0);
        float logoWidth = Math.max(1.0f, baseWidth * this.uiScale);
        float logoHeight = Math.max(1.0f, baseHeight * this.uiScale);
        return new Rect((this.width - logoWidth) / 2.0f + logo.offsetX() * this.uiScale, this.height * LOGO_BASELINE + logo.offsetY() * this.uiScale, logoWidth, logoHeight);
    }

    private Rect computeBar(EarlyLoadingOptions.BarOptions bar) {
        float minWidth = EarlyLoadingOptions.MIN_BAR_WIDTH * this.uiScale;
        float minHeight = EarlyLoadingOptions.MIN_BAR_HEIGHT * this.uiScale;
        float barWidth = Math.max(minWidth, Math.min(bar.width() * this.uiScale, Math.max(minWidth, this.width - 40.0f)));
        float barHeight = Math.max(minHeight, Math.min(bar.height() * this.uiScale, Math.max(minHeight, this.height / 6.0f)));
        // The bar always stays a bit away from the window edges
        float edgeDistance = BAR_MIN_EDGE_DISTANCE * this.uiScale;
        float x = EarlyLoadingMath.clamp((this.width - barWidth) / 2.0f + bar.offsetX() * this.uiScale, edgeDistance, Math.max(edgeDistance, this.width - barWidth - edgeDistance));
        float y = EarlyLoadingMath.clamp(this.barDefaultY + bar.offsetY() * this.uiScale, edgeDistance, Math.max(edgeDistance, this.height - barHeight - edgeDistance));
        return new Rect(x, y, barWidth, barHeight);
    }

    private Rect computeWatermark(WatermarkCorner corner, EarlyLoadingOptions.ImageOptions watermark, @Nullable EarlyLoadingCanvas.Texture texture) {
        int fallbackWidth = (texture != null && texture.width() > 0) ? texture.width() : WATERMARK_PLACEHOLDER_SIZE;
        int fallbackHeight = (texture != null && texture.height() > 0) ? texture.height() : WATERMARK_PLACEHOLDER_SIZE;
        float watermarkWidth = Math.max(1.0f, ((watermark.width() > 0) ? watermark.width() : fallbackWidth) * this.uiScale);
        float watermarkHeight = Math.max(1.0f, ((watermark.height() > 0) ? watermark.height() : fallbackHeight) * this.uiScale);
        float x = (corner.isRight() ? this.width - watermarkWidth : 0.0f) + watermark.offsetX() * this.uiScale;
        float y = (corner.isBottom() ? this.height - watermarkHeight : 0.0f) + watermark.offsetY() * this.uiScale;
        return new Rect(x, y, watermarkWidth, watermarkHeight);
    }

    /** The options this layout got made for. */
    @NotNull
    public EarlyLoadingOptions options() {
        return this.options;
    }

    public float width() {
        return this.width;
    }

    public float height() {
        return this.height;
    }

    /** The size of the window relative to the reference size the layout got made for. */
    public float uiScale() {
        return this.uiScale;
    }

    /** The size of a pixel of Minecraft's GUI at the current window size, in canvas units. Used for the thickness of the Vanilla-like bar frame. */
    public float pixelScale() {
        return this.pixelScale;
    }

    /** Where the background image gets drawn, or {@code null} if there is no background image. Can be bigger than the window. */
    @Nullable
    public Rect background() {
        return this.background;
    }

    /** Where the logo goes. Also gets computed when the logo is hidden or has no image, so the editor can show it. */
    @NotNull
    public Rect logo() {
        return this.logo;
    }

    /** If the logo is visible in the early window. The progress bar gets placed differently without a visible logo. */
    public boolean isLogoShown() {
        return this.logoShown;
    }

    @NotNull
    public Rect bar() {
        return this.bar;
    }

    /** Where the watermark goes. Watermarks without image get the size of a placeholder, so the editor can show them. */
    @NotNull
    public Rect watermark(@NotNull WatermarkCorner corner) {
        return this.watermarks.get(corner);
    }

    /** Where the bar of the usage indicator goes. */
    @NotNull
    public Rect usageIndicator(@NotNull UsageIndicatorType type) {
        return this.usageIndicators.get(type);
    }

    /** Where the text below the progress bar got drawn, or {@code null} if it got no text. */
    @Nullable
    public Rect barText() {
        return this.barText;
    }

    /** Where the text below the bar of the usage indicator got drawn, or {@code null} if it got no text. */
    @Nullable
    public Rect usageIndicatorText(@NotNull UsageIndicatorType type) {
        return this.usageIndicatorTexts.get(type);
    }

    /** The area of the logger overlay, sized for the max amount of lines, or {@code null} if the logger didn't get drawn. */
    @Nullable
    public Rect logger() {
        return this.logger;
    }

    /** The scale of texts below bars, before the text scale of the element gets applied. */
    float textScale() {
        return this.textScale;
    }

    float loggerTextScale() {
        return this.loggerTextScale;
    }

    float loggerLineHeight() {
        return this.loggerLineHeight;
    }

    float loggerX() {
        return this.loggerX;
    }

    float loggerBottom() {
        return this.loggerBottom;
    }

    @NotNull
    public Placement logoPlacement(@NotNull Rect rect) {
        return new Placement(Math.max(1, unscale(rect.width())), Math.max(1, unscale(rect.height())),
                unscale(rect.x() - (this.width - rect.width()) / 2.0f), unscale(rect.y() - this.height * LOGO_BASELINE));
    }

    @NotNull
    public Placement barPlacement(@NotNull Rect rect) {
        return new Placement(Math.max(EarlyLoadingOptions.MIN_BAR_WIDTH, unscale(rect.width())), Math.max(EarlyLoadingOptions.MIN_BAR_HEIGHT, unscale(rect.height())),
                unscale(rect.x() - (this.width - rect.width()) / 2.0f), unscale(rect.y() - this.barDefaultY));
    }

    @NotNull
    public Placement watermarkPlacement(@NotNull WatermarkCorner corner, @NotNull Rect rect) {
        float anchorX = corner.isRight() ? this.width - rect.width() : 0.0f;
        float anchorY = corner.isBottom() ? this.height - rect.height() : 0.0f;
        return new Placement(Math.max(1, unscale(rect.width())), Math.max(1, unscale(rect.height())), unscale(rect.x() - anchorX), unscale(rect.y() - anchorY));
    }

    @NotNull
    public Placement usageIndicatorPlacement(@NotNull Rect rect) {
        return new Placement(Math.max(EarlyLoadingOptions.MIN_INDICATOR_WIDTH, unscale(rect.width())), Math.max(EarlyLoadingOptions.MIN_INDICATOR_HEIGHT, unscale(rect.height())),
                unscale(rect.x() - (this.width - rect.width()) / 2.0f), unscale(rect.y()));
    }

    /** The logger has no size options, so only the offsets of the placement matter. */
    @NotNull
    public Placement loggerPlacement(@NotNull Rect rect) {
        float margin = LOGGER_MARGIN * this.loggerTextScale;
        return new Placement(0, 0, unscale(rect.x() - margin), unscale(rect.bottom() - (this.height - margin)));
    }

    private int unscale(float value) {
        return Math.round(value / this.uiScale);
    }

    /**
     * A rectangle in canvas units.
     */
    public record Rect(float x, float y, float width, float height) {

        public float right() {
            return this.x + this.width;
        }

        public float bottom() {
            return this.y + this.height;
        }

        public boolean contains(double px, double py) {
            return px >= this.x && px <= this.right() && py >= this.y && py <= this.bottom();
        }

    }

    /**
     * Option values that put an element at a specific spot.
     */
    public record Placement(int width, int height, int offsetX, int offsetY) {
    }

    /**
     * The area the early window renders to.
     *
     * @param width Width of the canvas in canvas units.
     * @param framebufferWidth Width of the canvas in actual pixels. Differs from the canvas width on screens with display scaling.
     * @param referenceWidth Width of the window the layout got made for. The layout scales with the window, relative to this size.
     */
    public record Viewport(float width, float height, int framebufferWidth, int framebufferHeight, float referenceWidth, float referenceHeight) {

        /** The size of the window relative to the reference size. */
        public float uiScale() {
            float scale = Math.min(this.width / Math.max(1.0f, this.referenceWidth), this.height / Math.max(1.0f, this.referenceHeight));
            return Math.max(0.1f, scale);
        }

        /**
         * The size of a pixel of Minecraft's GUI in canvas units. Minecraft picks the biggest GUI scale that still fits at least 320x240 GUI pixels
         * into the window, so this does the same.
         */
        public float pixelScale() {
            int safeWidth = Math.max(1, this.framebufferWidth);
            int safeHeight = Math.max(1, this.framebufferHeight);
            int guiScale = 1;
            while (guiScale < 8 && safeWidth / (guiScale + 1) >= 320 && safeHeight / (guiScale + 1) >= 240) {
                guiScale++;
            }
            return guiScale * (Math.max(1.0f, this.width) / safeWidth);
        }

    }

}
