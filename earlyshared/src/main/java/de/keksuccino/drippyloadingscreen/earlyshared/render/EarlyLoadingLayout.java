package de.keksuccino.drippyloadingscreen.earlyshared.render;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingGuiScale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.EnumMap;

/**
 * Where every element of the early window goes, in GUI pixels. The early window and the editor preview both use this layout, so the preview
 * always matches the real early window.<br><br>
 *
 * Everything is laid out in whole GUI pixels with Minecraft's GUI scale, like Minecraft's own screens. Logo and progress bar default to the exact
 * math of Minecraft's loading screen ({@code LoadingOverlay}), so they don't move when Minecraft's loading screen takes over.
 * The placement methods turn an element rectangle back into option values, for moving and resizing elements in the editor.
 */
public final class EarlyLoadingLayout {

    /** The vertical center of Minecraft's progress bar, as share of the window height. */
    static final double VANILLA_BAR_CENTER = 0.8325;
    static final int VANILLA_BAR_HEIGHT = 10;
    /** Width to height of Minecraft's Mojang Studios logo. */
    static final float VANILLA_LOGO_ASPECT_RATIO = 4.0f;
    static final int TEXT_SPACING = 2;
    static final int LOGGER_MARGIN = 4;
    static final int LOGGER_MAX_VISIBLE_LINES = 6;
    /** Size of watermarks without an image and without a configured size, so the editor can still show them. */
    static final int WATERMARK_PLACEHOLDER_SIZE = 64;

    private final EarlyLoadingOptions options;
    private final int width;
    private final int height;
    private final int guiScale;
    @Nullable
    private final Rect background;
    private final Rect logo;
    private final Rect bar;
    private final EnumMap<WatermarkCorner, Rect> watermarks = new EnumMap<>(WatermarkCorner.class);
    private final EnumMap<UsageIndicatorType, Rect> usageIndicators = new EnumMap<>(UsageIndicatorType.class);
    private final int loggerX;
    private final int loggerBottom;
    // Text bounds depend on the font, so the renderer fills them in while drawing
    @Nullable
    Rect barText;
    final EnumMap<UsageIndicatorType, Rect> usageIndicatorTexts = new EnumMap<>(UsageIndicatorType.class);
    @Nullable
    Rect logger;

    EarlyLoadingLayout(@NotNull EarlyLoadingOptions options, @NotNull Viewport viewport, @NotNull EarlyLoadingTextures<?> textures) {
        this.options = options;
        this.width = Math.max(1, viewport.width());
        this.height = Math.max(1, viewport.height());
        this.guiScale = Math.max(1, viewport.guiScale());
        this.background = computeBackground(textures.background());
        this.logo = computeLogo(options.logo(), textures.logo(), textures.isBundledMojangLogo());
        this.bar = computeBar(options.bar());
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            this.watermarks.put(corner, computeWatermark(corner, options.watermark(corner), textures.watermark(corner)));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingOptions.UsageIndicatorOptions indicator = options.usageIndicator(type);
            // Indicators are anchored at the top center of the window
            this.usageIndicators.put(type, new Rect(this.width / 2 + indicator.offsetX() - indicator.width() / 2, indicator.offsetY(), indicator.width(), indicator.height()));
        }
        // The logger is anchored at the bottom left corner of the window and grows upwards
        this.loggerX = LOGGER_MARGIN + options.logger().offsetX();
        this.loggerBottom = this.height - LOGGER_MARGIN + options.logger().offsetY();
    }

    /**
     * Where Minecraft's loading screen draws its Mojang Studios logo, the same math as {@code LoadingOverlay#extractRenderState}.
     */
    @NotNull
    public static Rect vanillaLogo(int guiWidth, int guiHeight) {
        double logoHeight = Math.min(guiWidth * 0.75, guiHeight) * 0.25;
        int halfHeight = (int) (logoHeight * 0.5);
        int halfWidth = (int) (logoHeight * VANILLA_LOGO_ASPECT_RATIO * 0.5);
        return new Rect(guiWidth / 2 - halfWidth, guiHeight / 2 - halfHeight, halfWidth * 2, (int) logoHeight);
    }

    /**
     * Where Minecraft's loading screen draws its progress bar: as wide as the logo, 10 pixels high, centered at 83.25% of the window height.
     */
    @NotNull
    public static Rect vanillaBar(int guiWidth, int guiHeight) {
        Rect logo = vanillaLogo(guiWidth, guiHeight);
        return new Rect(guiWidth / 2 - (int) logo.width() / 2, vanillaBarCenterY(guiHeight) - VANILLA_BAR_HEIGHT / 2, logo.width(), VANILLA_BAR_HEIGHT);
    }

    /** The vertical center of Minecraft's progress bar, in GUI pixels. Other bars get centered on it too. */
    public static int vanillaBarCenterY(int guiHeight) {
        return (int) (guiHeight * VANILLA_BAR_CENTER);
    }

    @Nullable
    private Rect computeBackground(@Nullable EarlyLoadingCanvas.Texture texture) {
        if (texture == null) {
            return null;
        }
        if (!this.options.backgroundPreserveAspectRatio() || texture.width() <= 0 || texture.height() <= 0) {
            return new Rect(0, 0, this.width, this.height);
        }
        // Covers the whole window and crops what doesn't fit
        float textureRatio = (float) texture.width() / texture.height();
        if ((float) this.width / this.height > textureRatio) {
            int drawHeight = Math.round(this.width / textureRatio);
            return new Rect(0, (this.height - drawHeight) / 2, this.width, drawHeight);
        }
        int drawWidth = Math.round(this.height * textureRatio);
        return new Rect((this.width - drawWidth) / 2, 0, drawWidth, this.height);
    }

    private Rect computeLogo(EarlyLoadingOptions.ImageOptions logo, @Nullable EarlyLoadingCanvas.Texture texture, boolean bundledMojangLogo) {
        Rect vanilla = vanillaLogo(this.width, this.height);
        float aspectRatio = (texture == null || bundledMojangLogo || texture.width() <= 0 || texture.height() <= 0) ? VANILLA_LOGO_ASPECT_RATIO : (float) texture.width() / texture.height();
        int logoWidth;
        int logoHeight;
        if (logo.width() > 0 && logo.height() > 0) {
            logoWidth = logo.width();
            logoHeight = logo.height();
        } else if (logo.width() > 0) {
            logoWidth = logo.width();
            logoHeight = Math.max(1, Math.round(logoWidth / aspectRatio));
        } else if (logo.height() > 0) {
            logoHeight = logo.height();
            logoWidth = Math.max(1, Math.round(logoHeight * aspectRatio));
        } else if (aspectRatio == VANILLA_LOGO_ASPECT_RATIO) {
            logoWidth = (int) vanilla.width();
            logoHeight = (int) vanilla.height();
        } else if (aspectRatio > vanilla.width() / vanilla.height()) {
            // Other logos fit into the area of Minecraft's logo
            logoWidth = (int) vanilla.width();
            logoHeight = Math.max(1, Math.round(logoWidth / aspectRatio));
        } else {
            logoHeight = (int) vanilla.height();
            logoWidth = Math.max(1, Math.round(logoHeight * aspectRatio));
        }
        return new Rect(this.width / 2 + logo.offsetX() - logoWidth / 2, this.height / 2 + logo.offsetY() - logoHeight / 2, logoWidth, logoHeight);
    }

    private Rect computeBar(EarlyLoadingOptions.BarOptions bar) {
        int barWidth = (bar.width() > 0) ? bar.width() : (int) vanillaLogo(this.width, this.height).width();
        int barHeight = (bar.height() > 0) ? bar.height() : VANILLA_BAR_HEIGHT;
        return new Rect(this.width / 2 + bar.offsetX() - barWidth / 2, vanillaBarCenterY(this.height) + bar.offsetY() - barHeight / 2, barWidth, barHeight);
    }

    private Rect computeWatermark(WatermarkCorner corner, EarlyLoadingOptions.ImageOptions watermark, @Nullable EarlyLoadingCanvas.Texture texture) {
        int fallbackWidth = (texture != null && texture.width() > 0) ? texture.width() : WATERMARK_PLACEHOLDER_SIZE;
        int fallbackHeight = (texture != null && texture.height() > 0) ? texture.height() : WATERMARK_PLACEHOLDER_SIZE;
        int watermarkWidth = (watermark.width() > 0) ? watermark.width() : fallbackWidth;
        int watermarkHeight = (watermark.height() > 0) ? watermark.height() : fallbackHeight;
        int x = (corner.isRight() ? this.width - watermarkWidth : 0) + watermark.offsetX();
        int y = (corner.isBottom() ? this.height - watermarkHeight : 0) + watermark.offsetY();
        return new Rect(x, y, watermarkWidth, watermarkHeight);
    }

    /** The options this layout got made for. */
    @NotNull
    public EarlyLoadingOptions options() {
        return this.options;
    }

    /** Width of the window in GUI pixels. */
    public int width() {
        return this.width;
    }

    /** Height of the window in GUI pixels. */
    public int height() {
        return this.height;
    }

    /** Minecraft's GUI scale for the window: the size of a GUI pixel in physical pixels. */
    public int guiScale() {
        return this.guiScale;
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

    int loggerX() {
        return this.loggerX;
    }

    int loggerBottom() {
        return this.loggerBottom;
    }

    /**
     * The scale texts get drawn with. Font pixels always cover whole physical pixels, so texts stay as crisp and blocky as Minecraft's own.
     *
     * @param textScale The text scale of the element.
     */
    float textScale(float textScale) {
        return Math.max(1, Math.round(textScale * this.guiScale)) / (float) this.guiScale;
    }

    /** Rounds the GUI coordinate to the nearest physical pixel. */
    float snap(float value) {
        return Math.round(value * this.guiScale) / (float) this.guiScale;
    }

    @NotNull
    public Placement logoPlacement(@NotNull Rect rect) {
        int logoWidth = Math.max(1, Math.round(rect.width()));
        int logoHeight = Math.max(1, Math.round(rect.height()));
        return new Placement(logoWidth, logoHeight, Math.round(rect.x()) - this.width / 2 + logoWidth / 2, Math.round(rect.y()) - this.height / 2 + logoHeight / 2);
    }

    @NotNull
    public Placement barPlacement(@NotNull Rect rect) {
        int barWidth = Math.max(EarlyLoadingOptions.MIN_BAR_WIDTH, Math.round(rect.width()));
        int barHeight = Math.max(EarlyLoadingOptions.MIN_BAR_HEIGHT, Math.round(rect.height()));
        return new Placement(barWidth, barHeight, Math.round(rect.x()) - this.width / 2 + barWidth / 2, Math.round(rect.y()) - vanillaBarCenterY(this.height) + barHeight / 2);
    }

    @NotNull
    public Placement watermarkPlacement(@NotNull WatermarkCorner corner, @NotNull Rect rect) {
        int watermarkWidth = Math.max(1, Math.round(rect.width()));
        int watermarkHeight = Math.max(1, Math.round(rect.height()));
        int anchorX = corner.isRight() ? this.width - watermarkWidth : 0;
        int anchorY = corner.isBottom() ? this.height - watermarkHeight : 0;
        return new Placement(watermarkWidth, watermarkHeight, Math.round(rect.x()) - anchorX, Math.round(rect.y()) - anchorY);
    }

    @NotNull
    public Placement usageIndicatorPlacement(@NotNull Rect rect) {
        int indicatorWidth = Math.max(EarlyLoadingOptions.MIN_INDICATOR_WIDTH, Math.round(rect.width()));
        int indicatorHeight = Math.max(EarlyLoadingOptions.MIN_INDICATOR_HEIGHT, Math.round(rect.height()));
        return new Placement(indicatorWidth, indicatorHeight, Math.round(rect.x()) - this.width / 2 + indicatorWidth / 2, Math.round(rect.y()));
    }

    /** The logger has no size options, so only the offsets of the placement matter. */
    @NotNull
    public Placement loggerPlacement(@NotNull Rect rect) {
        return new Placement(0, 0, Math.round(rect.x()) - LOGGER_MARGIN, Math.round(rect.bottom()) - (this.height - LOGGER_MARGIN));
    }

    /**
     * A rectangle in GUI pixels.
     */
    public record Rect(float x, float y, float width, float height) {

        public float right() {
            return this.x + this.width;
        }

        public float bottom() {
            return this.y + this.height;
        }

        public float centerX() {
            return this.x + this.width / 2.0f;
        }

        public float centerY() {
            return this.y + this.height / 2.0f;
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
     * The area the early window renders to, in GUI pixels.
     *
     * @param guiScale Minecraft's GUI scale: the size of a GUI pixel in physical pixels.
     */
    public record Viewport(int width, int height, int guiScale) {

        /**
         * The viewport of a framebuffer, sized in GUI pixels like Minecraft does it.
         */
        @NotNull
        public static Viewport ofFramebuffer(int framebufferWidth, int framebufferHeight, int guiScale) {
            return new Viewport(EarlyLoadingGuiScale.scaledSize(framebufferWidth, guiScale), EarlyLoadingGuiScale.scaledSize(framebufferHeight, guiScale), guiScale);
        }

    }

}
