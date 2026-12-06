package de.keksuccino.drippyloadingscreen.earlyshared.options;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Map;

/**
 * The early loading options, parsed and sanitized by {@link EarlyLoadingOptionsParser}. Colors are ARGB ints, texture paths are {@code null} if
 * the element has no image, and sizes and offsets are in GUI pixels.
 *
 * @param windowWidthOverride The width of the window, or a value of 0 or less to use the width of the mod loader's config.
 * @param customBackgroundColor {@code null} if the background color follows Minecraft's "Monochrome Logo" setting.
 */
public record EarlyLoadingOptions(
        @NotNull String windowTitle,
        int windowWidthOverride,
        int windowHeightOverride,
        @Nullable String backgroundTexturePath,
        boolean backgroundPreserveAspectRatio,
        @Nullable Integer customBackgroundColor,
        @NotNull ImageOptions logo,
        @NotNull BarOptions bar,
        @NotNull Map<WatermarkCorner, ImageOptions> watermarks,
        @NotNull LoggerOptions logger,
        @NotNull Map<UsageIndicatorType, UsageIndicatorOptions> usageIndicators
) {

    /** The smallest bar that still shows its frame, the gap and a fill of one pixel, like Minecraft's progress bar. */
    public static final int MIN_BAR_WIDTH = 16;
    public static final int MIN_BAR_HEIGHT = 5;
    public static final int MIN_INDICATOR_WIDTH = 8;
    public static final int MIN_INDICATOR_HEIGHT = 5;
    public static final float MIN_TEXT_SCALE = 0.5f;
    public static final float MAX_TEXT_SCALE = 3.0f;

    @NotNull
    public ImageOptions watermark(@NotNull WatermarkCorner corner) {
        return this.watermarks.get(corner);
    }

    @NotNull
    public UsageIndicatorOptions usageIndicator(@NotNull UsageIndicatorType type) {
        return this.usageIndicators.get(type);
    }

    /**
     * @param darkMojangBackground If Minecraft's "Monochrome Logo" setting is on, which makes the loading screen black instead of red.
     */
    public int backgroundColor(boolean darkMojangBackground) {
        if (this.customBackgroundColor != null) {
            return this.customBackgroundColor;
        }
        return darkMojangBackground ? EarlyLoadingColors.MOJANG_DARK : EarlyLoadingColors.MOJANG_RED;
    }

    /**
     * @param width The configured width, or {@link EarlyLoadingSettings#VANILLA_SIZE} for the automatic size: the size of the logo in Minecraft's
     *              loading screen for the logo, and the size of the image for watermarks.
     * @param hidden Always {@code false} for elements that can't get hidden.
     */
    public record ImageOptions(@Nullable String texturePath, int width, int height, int offsetX, int offsetY, boolean hidden) {
    }

    /**
     * @param width The configured width, or {@link EarlyLoadingSettings#VANILLA_SIZE} for the width of Minecraft's progress bar.
     * @param showText If the text below the bar is visible. The text supports the placeholders of {@code EarlyLoadingText#formatProgressText}.
     */
    public record BarOptions(@Nullable String backgroundTexturePath, @Nullable String progressTexturePath, int width, int height, int offsetX, int offsetY, boolean hidden, int frameColor, int fillColor, boolean showText, @NotNull String text, int textColor, float textScale) {
    }

    public record LoggerOptions(boolean hidden, int textColor, int offsetX, int offsetY, float textScale) {
    }

    /**
     * Options of a CPU or memory usage indicator. Its text supports the placeholders of {@link UsageIndicatorType}.
     */
    public record UsageIndicatorOptions(boolean hidden, int width, int height, int offsetX, int offsetY, @Nullable String backgroundTexturePath, @Nullable String fillTexturePath, int frameColor, int lowUsageColor, int highUsageColor, int textColor, @NotNull String text, float textScale) {

        /** The color of the bar fill at the given usage, blended from the low to the high usage color. */
        public int fillColor(float usage) {
            return EarlyLoadingColors.lerp(this.lowUsageColor, this.highUsageColor, usage);
        }

    }

}
