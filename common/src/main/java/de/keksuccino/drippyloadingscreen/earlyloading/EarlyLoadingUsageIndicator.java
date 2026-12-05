package de.keksuccino.drippyloadingscreen.earlyloading;

import de.keksuccino.drippyloadingscreen.Options;
import de.keksuccino.drippyloadingscreen.earlyloading.SystemUsageSampler.UsageSnapshot;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The CPU and memory usage indicators of the early loading screen, as seen by the early loading editor.<br>
 * The placeholder, text and color logic mirrors {@code UsageIndicatorType} and {@code EarlyWindowUsageIndicatorRenderer} of the early window
 * module, which ships as its own jar, so the editor preview matches the real early window. Keep both in sync.
 */
public enum EarlyLoadingUsageIndicator {

    CPU("cpu"),
    MEMORY("memory");

    /** Usage in percent. Supported by all indicators. */
    public static final String USAGE_PLACEHOLDER = "{usage}";
    /** Used memory in MB. Only supported by the memory indicator. */
    public static final String USED_PLACEHOLDER = "{used}";
    /** Max memory in MB. Only supported by the memory indicator. */
    public static final String MAX_PLACEHOLDER = "{max}";
    public static final int MIN_WIDTH = 16;
    public static final int MIN_HEIGHT = 4;
    public static final float MIN_TEXT_SCALE = 0.5f;
    public static final float MAX_TEXT_SCALE = 3.0f;
    private static final String UNKNOWN_VALUE = "?";
    private static final long BYTES_PER_MEGABYTE = 1024L * 1024L;
    private static final int TEXT_MAX_LENGTH = 128;

    private final String key;

    EarlyLoadingUsageIndicator(@NotNull String key) {
        this.key = key;
    }

    /** The name of the indicator in option keys and context menu entry identifiers. */
    @NotNull
    public String getKey() {
        return this.key;
    }

    @NotNull
    public OptionAccess options(@NotNull Options options) {
        return switch (this) {
            case CPU -> new OptionAccess(
                    options.earlyLoadingHideCpuIndicator,
                    options.earlyLoadingCpuIndicatorWidth,
                    options.earlyLoadingCpuIndicatorHeight,
                    options.earlyLoadingCpuIndicatorPositionOffsetX,
                    options.earlyLoadingCpuIndicatorPositionOffsetY,
                    options.earlyLoadingCpuIndicatorBackgroundTexturePath,
                    options.earlyLoadingCpuIndicatorFillTexturePath,
                    options.earlyLoadingCpuIndicatorFrameColor,
                    options.earlyLoadingCpuIndicatorLowUsageColor,
                    options.earlyLoadingCpuIndicatorHighUsageColor,
                    options.earlyLoadingCpuIndicatorTextColor,
                    options.earlyLoadingCpuIndicatorText,
                    options.earlyLoadingCpuIndicatorTextScale
            );
            case MEMORY -> new OptionAccess(
                    options.earlyLoadingHideMemoryIndicator,
                    options.earlyLoadingMemoryIndicatorWidth,
                    options.earlyLoadingMemoryIndicatorHeight,
                    options.earlyLoadingMemoryIndicatorPositionOffsetX,
                    options.earlyLoadingMemoryIndicatorPositionOffsetY,
                    options.earlyLoadingMemoryIndicatorBackgroundTexturePath,
                    options.earlyLoadingMemoryIndicatorFillTexturePath,
                    options.earlyLoadingMemoryIndicatorFrameColor,
                    options.earlyLoadingMemoryIndicatorLowUsageColor,
                    options.earlyLoadingMemoryIndicatorHighUsageColor,
                    options.earlyLoadingMemoryIndicatorTextColor,
                    options.earlyLoadingMemoryIndicatorText,
                    options.earlyLoadingMemoryIndicatorTextScale
            );
        };
    }

    /** Returns the usage between 0 and 1, or a negative value if unknown. */
    public float usage(@NotNull UsageSnapshot snapshot) {
        return switch (this) {
            case CPU -> snapshot.cpuLoad() < 0.0f ? -1.0f : Math.min(1.0f, snapshot.cpuLoad());
            case MEMORY -> snapshot.memoryUsage();
        };
    }

    /** Replaces the placeholders of the given text template with the values of the given snapshot. */
    @NotNull
    public String formatText(@Nullable String template, @NotNull UsageSnapshot snapshot) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        String text = template;
        if (text.contains(USAGE_PLACEHOLDER)) {
            float usage = usage(snapshot);
            text = text.replace(USAGE_PLACEHOLDER, usage < 0.0f ? UNKNOWN_VALUE : Integer.toString(Math.round(usage * 100.0f)));
        }
        if (this == MEMORY) {
            if (text.contains(USED_PLACEHOLDER)) {
                text = text.replace(USED_PLACEHOLDER, formatMegabytes(snapshot.usedMemoryBytes()));
            }
            if (text.contains(MAX_PLACEHOLDER)) {
                text = text.replace(MAX_PLACEHOLDER, formatMegabytes(snapshot.maxMemoryBytes()));
            }
        }
        return text;
    }

    private static String formatMegabytes(long bytes) {
        return bytes <= 0L ? UNKNOWN_VALUE : Long.toString(bytes / BYTES_PER_MEGABYTE);
    }

    /**
     * The early window renders text with STB Easy Font, which only supports printable ASCII characters, so everything else gets replaced.
     * The editor does the same, to show what the early window will actually render.
     */
    @NotNull
    public static String sanitizeText(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int length = Math.min(text.length(), TEXT_MAX_LENGTH);
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char ch = text.charAt(i);
            builder.append((ch < 32 || ch > 126) ? '?' : ch);
        }
        return builder.toString().strip();
    }

    /** Interpolates every ARGB channel between the two colors. */
    public static int lerpColor(int from, int to, float progress) {
        float t = Math.clamp(progress, 0.0f, 1.0f);
        int a = lerpChannel(from >>> 24, to >>> 24, t);
        int r = lerpChannel((from >> 16) & 0xFF, (to >> 16) & 0xFF, t);
        int g = lerpChannel((from >> 8) & 0xFF, (to >> 8) & 0xFF, t);
        int b = lerpChannel(from & 0xFF, to & 0xFF, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lerpChannel(int from, int to, float progress) {
        return Math.round(from + (to - from) * progress);
    }

    /**
     * Parses a FancyMenu HEX color ({@code #RRGGBB} or {@code #RRGGBBAA}), falling back to the option's default color if it's invalid.
     */
    private static int parseColor(@NotNull Options.Option<String> option, @Nullable ColorPreview preview) {
        String value = (preview != null && preview.option() == option) ? preview.hex() : option.getValue();
        DrawableColor color = parseColorOrNull(value);
        if (color == null) {
            color = parseColorOrNull(option.getDefaultValue());
        }
        return (color != null) ? color.getColorInt() : 0xFFFFFFFF;
    }

    @Nullable
    private static DrawableColor parseColorOrNull(@Nullable String hex) {
        if (hex == null || hex.isBlank()) {
            return null;
        }
        DrawableColor color = DrawableColor.of(hex);
        return (color == DrawableColor.EMPTY) ? null : color;
    }

    public record OptionAccess(
            Options.Option<Boolean> hidden,
            Options.Option<Integer> width,
            Options.Option<Integer> height,
            Options.Option<Integer> offsetX,
            Options.Option<Integer> offsetY,
            Options.Option<String> backgroundTexturePath,
            Options.Option<String> fillTexturePath,
            Options.Option<String> frameColor,
            Options.Option<String> lowUsageColor,
            Options.Option<String> highUsageColor,
            Options.Option<String> textColor,
            Options.Option<String> text,
            Options.Option<Float> textScale
    ) {

        /**
         * Reads the current option values, sanitized the same way the early window does.
         *
         * @param preview A color that is currently being picked and should be shown instead of the saved value of its option.
         */
        @NotNull
        public Settings read(@Nullable ColorPreview preview) {
            String rawText = this.text.getValue();
            return new Settings(
                    this.hidden.getValue(),
                    Math.max(MIN_WIDTH, this.width.getValue()),
                    Math.max(MIN_HEIGHT, this.height.getValue()),
                    this.offsetX.getValue(),
                    this.offsetY.getValue(),
                    this.backgroundTexturePath.getValue(),
                    this.fillTexturePath.getValue(),
                    parseColor(this.frameColor, preview),
                    parseColor(this.lowUsageColor, preview),
                    parseColor(this.highUsageColor, preview),
                    parseColor(this.textColor, preview),
                    (rawText != null) ? rawText : "",
                    Math.clamp(this.textScale.getValue(), MIN_TEXT_SCALE, MAX_TEXT_SCALE)
            );
        }

    }

    /**
     * Snapshot of the option values of one indicator. Colors are ARGB ints.
     */
    public record Settings(
            boolean hidden,
            int width,
            int height,
            int offsetX,
            int offsetY,
            String backgroundTexturePath,
            String fillTexturePath,
            int frameColor,
            int lowUsageColor,
            int highUsageColor,
            int textColor,
            String text,
            float textScale
    ) {

        /** The color of the bar fill at the given usage, blended from the low to the high usage color. */
        public int fillColor(float usage) {
            return lerpColor(this.lowUsageColor, this.highUsageColor, usage);
        }

    }

    /**
     * An unsaved color of a color option, shown while the user is still picking it, so the options file doesn't get rewritten for every
     * small change of the color picker.
     */
    public record ColorPreview(@NotNull Options.Option<String> option, @NotNull String hex) {}

}
