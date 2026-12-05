package de.keksuccino.drippyloadingscreen.earlywindow.window.config;

import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.UsageIndicatorType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Minimal parser for {@code config/drippyloadingscreen/options.txt}. Only the early-loading keys matter here, so the
 * parser intentionally ignores everything else and keeps the implementation lightweight (no dependency on Drippy code).
 */
public final class EarlyLoadingOptionsLoader {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String SECTION_PREFIX = "##[";
    private static final String[] PLACEHOLDER_TEXTURE_VALUES = {
            "/config/fancymenu/assets/some_image.png",
            "/config/fancymenu/assets/some_bar_background_image.png",
            "/config/fancymenu/assets/some_bar_progress_image.png"
    };

    private final Path optionsFile;

    public EarlyLoadingOptionsLoader(Path configDirectory) {
        this.optionsFile = configDirectory.resolve("drippyloadingscreen").resolve("options.txt");
    }

    public EarlyLoadingOptions load() {
        EarlyLoadingOptions defaults = EarlyLoadingOptions.defaults();
        if (!Files.isRegularFile(this.optionsFile)) {
            LOGGER.debug("Early loading options file {} not found, using defaults", this.optionsFile);
            return defaults;
        }

        Map<String, String> values = new HashMap<>();
        try {
            for (String rawLine : Files.readAllLines(this.optionsFile, StandardCharsets.UTF_8)) {
                parseLine(rawLine, values);
            }
        } catch (IOException ioException) {
            LOGGER.warn("Failed to read Drippy options from {}", this.optionsFile, ioException);
            return defaults;
        }

        return new EarlyLoadingOptions(
                sanitizeTextureValue(values.get("early_loading_background_texture_path")),
                parseBoolean(values.get("early_loading_background_preserve_aspect_ratio"), defaults.backgroundPreserveAspectRatio()),
                sanitizeTextureValue(values.get("early_loading_logo_texture_path")),
                parseInt(values.get("early_loading_logo_width"), defaults.logoWidth()),
                parseInt(values.get("early_loading_logo_height"), defaults.logoHeight()),
                parseInt(values.get("early_loading_logo_position_offset_x"), defaults.logoOffsetX()),
                parseInt(values.get("early_loading_logo_position_offset_y"), defaults.logoOffsetY()),
                sanitizeTitle(values.get("early_loading_window_title"), defaults.windowTitle()),
                sanitizeTextureValue(values.get("early_loading_bar_background_texture_path")),
                sanitizeTextureValue(values.get("early_loading_bar_progress_texture_path")),
                parseInt(values.get("early_loading_bar_width"), defaults.barWidth()),
                parseInt(values.get("early_loading_bar_height"), defaults.barHeight()),
                parseInt(values.get("early_loading_bar_position_offset_x"), defaults.barOffsetX()),
                parseInt(values.get("early_loading_bar_position_offset_y"), defaults.barOffsetY()),
                parseInt(values.get("early_loading_window_width"), defaults.windowWidthOverride()),
                parseInt(values.get("early_loading_window_height"), defaults.windowHeightOverride()),
                parseBoolean(values.get("early_loading_hide_logo"), defaults.hideLogo()),
                parseBoolean(values.get("early_loading_hide_bar"), defaults.hideBar()),
                parseBoolean(values.get("early_loading_hide_logger"), defaults.hideLogger()),
                sanitizeTextureValue(values.get("early_loading_top_left_watermark_texture_path")),
                parseInt(values.get("early_loading_top_left_watermark_width"), defaults.topLeftWatermarkWidth()),
                parseInt(values.get("early_loading_top_left_watermark_height"), defaults.topLeftWatermarkHeight()),
                parseInt(values.get("early_loading_top_left_watermark_position_offset_x"), defaults.topLeftWatermarkOffsetX()),
                parseInt(values.get("early_loading_top_left_watermark_position_offset_y"), defaults.topLeftWatermarkOffsetY()),
                sanitizeTextureValue(values.get("early_loading_top_right_watermark_texture_path")),
                parseInt(values.get("early_loading_top_right_watermark_width"), defaults.topRightWatermarkWidth()),
                parseInt(values.get("early_loading_top_right_watermark_height"), defaults.topRightWatermarkHeight()),
                parseInt(values.get("early_loading_top_right_watermark_position_offset_x"), defaults.topRightWatermarkOffsetX()),
                parseInt(values.get("early_loading_top_right_watermark_position_offset_y"), defaults.topRightWatermarkOffsetY()),
                sanitizeTextureValue(values.get("early_loading_bottom_left_watermark_texture_path")),
                parseInt(values.get("early_loading_bottom_left_watermark_width"), defaults.bottomLeftWatermarkWidth()),
                parseInt(values.get("early_loading_bottom_left_watermark_height"), defaults.bottomLeftWatermarkHeight()),
                parseInt(values.get("early_loading_bottom_left_watermark_position_offset_x"), defaults.bottomLeftWatermarkOffsetX()),
                parseInt(values.get("early_loading_bottom_left_watermark_position_offset_y"), defaults.bottomLeftWatermarkOffsetY()),
                sanitizeTextureValue(values.get("early_loading_bottom_right_watermark_texture_path")),
                parseInt(values.get("early_loading_bottom_right_watermark_width"), defaults.bottomRightWatermarkWidth()),
                parseInt(values.get("early_loading_bottom_right_watermark_height"), defaults.bottomRightWatermarkHeight()),
                parseInt(values.get("early_loading_bottom_right_watermark_position_offset_x"), defaults.bottomRightWatermarkOffsetX()),
                parseInt(values.get("early_loading_bottom_right_watermark_position_offset_y"), defaults.bottomRightWatermarkOffsetY()),
                parseUsageIndicator(values, UsageIndicatorType.CPU),
                parseUsageIndicator(values, UsageIndicatorType.MEMORY)
        );
    }

    private static UsageIndicatorOptions parseUsageIndicator(Map<String, String> values, UsageIndicatorType type) {
        UsageIndicatorOptions defaults = UsageIndicatorOptions.defaults(type);
        String prefix = "early_loading_" + type.optionKey() + "_indicator_";
        return new UsageIndicatorOptions(
                parseBoolean(values.get("early_loading_hide_" + type.optionKey() + "_indicator"), defaults.hidden()),
                Math.max(UsageIndicatorOptions.MIN_WIDTH, parseInt(values.get(prefix + "width"), defaults.width())),
                Math.max(UsageIndicatorOptions.MIN_HEIGHT, parseInt(values.get(prefix + "height"), defaults.height())),
                parseInt(values.get(prefix + "position_offset_x"), defaults.offsetX()),
                parseInt(values.get(prefix + "position_offset_y"), defaults.offsetY()),
                sanitizeTextureValue(values.get(prefix + "background_texture_path")),
                sanitizeTextureValue(values.get(prefix + "fill_texture_path")),
                parseColor(values.get(prefix + "frame_color"), defaults.frameColor()),
                parseColor(values.get(prefix + "low_usage_color"), defaults.lowUsageColor()),
                parseColor(values.get(prefix + "high_usage_color"), defaults.highUsageColor()),
                parseColor(values.get(prefix + "text_color"), defaults.textColor()),
                values.getOrDefault(prefix + "text", defaults.text()),
                Math.clamp(parseFloat(values.get(prefix + "text_scale"), defaults.textScale()), UsageIndicatorOptions.MIN_TEXT_SCALE, UsageIndicatorOptions.MAX_TEXT_SCALE)
        );
    }

    private static void parseLine(String rawLine, Map<String, String> values) {
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith("#") || line.startsWith(SECTION_PREFIX)) {
            return;
        }
        int typeSeparator = line.indexOf(':');
        int assignmentIndex = line.indexOf('=');
        if (typeSeparator <= 0 || assignmentIndex <= typeSeparator) {
            return;
        }
        String key = line.substring(typeSeparator + 1, assignmentIndex).trim();
        if (key.isEmpty()) {
            return;
        }
        String valuePortion = line.substring(assignmentIndex + 1).trim();
        if (valuePortion.endsWith(";")) {
            valuePortion = valuePortion.substring(0, valuePortion.length() - 1).trim();
        }
        if (valuePortion.length() >= 2 && valuePortion.startsWith("'") && valuePortion.endsWith("'")) {
            valuePortion = valuePortion.substring(1, valuePortion.length() - 1);
        }
        values.put(key, valuePortion);
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static float parseFloat(String raw, float fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            float value = Float.parseFloat(raw.trim());
            return Float.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    /**
     * Parses colors the same way FancyMenu's {@code DrawableColor} does: {@code #RRGGBB} or {@code #RRGGBBAA}, the {@code #} is optional.
     *
     * @return The color as ARGB int, or the fallback if the value is not a valid color.
     */
    static int parseColor(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        String hex = raw.replace(" ", "");
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() != 6 && hex.length() != 8) {
            return fallback;
        }
        try {
            long parsed = HexFormat.fromHexDigitsToLong(hex);
            if (hex.length() == 6) {
                return (int) (0xFF000000L | parsed);
            }
            int alpha = (int) (parsed & 0xFFL);
            int rgb = (int) (parsed >>> 8);
            return (alpha << 24) | rgb;
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static boolean parseBoolean(String raw, boolean fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "false".equals(normalized)) {
            return Boolean.parseBoolean(normalized);
        }
        return fallback;
    }

    private static String sanitizeTextureValue(String raw) {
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

    private static String sanitizeTitle(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
