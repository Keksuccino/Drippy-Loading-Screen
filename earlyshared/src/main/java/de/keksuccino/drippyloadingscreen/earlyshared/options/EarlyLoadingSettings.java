package de.keksuccino.drippyloadingscreen.earlyshared.options;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Keys and default values of the early loading options in Drippy's options file ({@code config/drippyloadingscreen/options.txt}).<br>
 * Drippy's {@code Options} class registers its early loading options with these settings, and the early window parses the options file with them,
 * so both always agree on keys and defaults.<br>
 * Sizes and offsets are in GUI pixels, like everything in Minecraft's screens. A size of {@value #VANILLA_SIZE} means the size Minecraft's own
 * loading screen uses for the element.
 */
public final class EarlyLoadingSettings {

    /** Example image paths of the default options. The files don't exist, so these paths mean "no image". */
    public static final String PLACEHOLDER_IMAGE = "/config/fancymenu/assets/some_image.png";
    public static final String PLACEHOLDER_BAR_BACKGROUND_IMAGE = "/config/fancymenu/assets/some_bar_background_image.png";
    public static final String PLACEHOLDER_BAR_PROGRESS_IMAGE = "/config/fancymenu/assets/some_bar_progress_image.png";
    /** An empty background color follows Minecraft's "Monochrome Logo" setting, like the early loading screen of the mod loader. */
    public static final String AUTOMATIC_COLOR = "";
    public static final String WHITE = "#FFFFFF";
    /** The size of the element in Minecraft's own loading screen. */
    public static final int VANILLA_SIZE = -1;
    /** The version of the layout options. Version 1 had sizes and offsets in pixels of a reference window size, see {@link EarlyLoadingOptionsMigration}. */
    public static final int CURRENT_LAYOUT_VERSION = 2;

    private static final List<Setting<?>> ALL = new ArrayList<>();

    public static final Setting<Integer> LAYOUT_VERSION = setting("early_loading_layout_version", CURRENT_LAYOUT_VERSION);
    public static final Setting<String> WINDOW_TITLE = setting("early_loading_window_title", "Minecraft");
    /** -1 uses the window size of the mod loader's config. */
    public static final Setting<Integer> WINDOW_WIDTH = setting("early_loading_window_width", -1);
    public static final Setting<Integer> WINDOW_HEIGHT = setting("early_loading_window_height", -1);
    public static final Setting<String> BACKGROUND_TEXTURE_PATH = setting("early_loading_background_texture_path", PLACEHOLDER_IMAGE);
    public static final Setting<Boolean> BACKGROUND_PRESERVE_ASPECT_RATIO = setting("early_loading_background_preserve_aspect_ratio", true);
    public static final Setting<String> BACKGROUND_COLOR = setting("early_loading_background_color", AUTOMATIC_COLOR);
    public static final ImageSettings LOGO = image("early_loading_logo_", "early_loading_hide_logo", VANILLA_SIZE, VANILLA_SIZE, 0, 0);
    public static final BarSettings BAR = bar();
    public static final Map<WatermarkCorner, ImageSettings> WATERMARKS = watermarks();
    public static final LoggerSettings LOGGER = logger();
    public static final Map<UsageIndicatorType, UsageIndicatorSettings> USAGE_INDICATORS = usageIndicators();

    private EarlyLoadingSettings() {
    }

    /** All early loading settings, in the order they got created. */
    @NotNull
    public static List<Setting<?>> all() {
        return Collections.unmodifiableList(ALL);
    }

    @NotNull
    public static ImageSettings watermark(@NotNull WatermarkCorner corner) {
        return WATERMARKS.get(corner);
    }

    @NotNull
    public static UsageIndicatorSettings usageIndicator(@NotNull UsageIndicatorType type) {
        return USAGE_INDICATORS.get(type);
    }

    private static <T> Setting<T> setting(String key, T defaultValue) {
        Setting<T> setting = new Setting<>(key, defaultValue);
        ALL.add(setting);
        return setting;
    }

    private static ImageSettings image(String keyPrefix, String hiddenKey, int width, int height, int offsetX, int offsetY) {
        return new ImageSettings(
                setting(keyPrefix + "texture_path", PLACEHOLDER_IMAGE),
                setting(keyPrefix + "width", width),
                setting(keyPrefix + "height", height),
                setting(keyPrefix + "position_offset_x", offsetX),
                setting(keyPrefix + "position_offset_y", offsetY),
                (hiddenKey != null) ? setting(hiddenKey, false) : null
        );
    }

    private static BarSettings bar() {
        String prefix = "early_loading_bar_";
        return new BarSettings(
                setting(prefix + "background_texture_path", PLACEHOLDER_BAR_BACKGROUND_IMAGE),
                setting(prefix + "progress_texture_path", PLACEHOLDER_BAR_PROGRESS_IMAGE),
                setting(prefix + "width", VANILLA_SIZE),
                setting(prefix + "height", VANILLA_SIZE),
                setting(prefix + "position_offset_x", 0),
                setting(prefix + "position_offset_y", 0),
                setting("early_loading_hide_bar", false),
                setting(prefix + "frame_color", WHITE),
                setting(prefix + "fill_color", WHITE),
                setting(prefix + "show_text", false),
                setting(prefix + "text", "{progress}%"),
                setting(prefix + "text_color", WHITE),
                setting(prefix + "text_scale", 1.0F)
        );
    }

    private static Map<WatermarkCorner, ImageSettings> watermarks() {
        EnumMap<WatermarkCorner, ImageSettings> watermarks = new EnumMap<>(WatermarkCorner.class);
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            // Watermarks have no hide option, because they only show up once they have an image
            watermarks.put(corner, image("early_loading_" + corner.optionKey() + "_watermark_", null, 50, 50, 0, 0));
        }
        return Collections.unmodifiableMap(watermarks);
    }

    private static LoggerSettings logger() {
        return new LoggerSettings(
                setting("early_loading_hide_logger", false),
                setting("early_loading_logger_text_color", WHITE),
                setting("early_loading_logger_position_offset_x", 0),
                setting("early_loading_logger_position_offset_y", 0),
                // Small like the log of NeoForge's own early loading screen, so it stays below the progress bar
                setting("early_loading_logger_text_scale", 0.5F)
        );
    }

    private static Map<UsageIndicatorType, UsageIndicatorSettings> usageIndicators() {
        EnumMap<UsageIndicatorType, UsageIndicatorSettings> indicators = new EnumMap<>(UsageIndicatorType.class);
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            String prefix = "early_loading_" + type.optionKey() + "_indicator_";
            // Both indicators sit next to each other at the top center of the window
            int offsetX = (type == UsageIndicatorType.CPU) ? 55 : -55;
            indicators.put(type, new UsageIndicatorSettings(
                    setting("early_loading_hide_" + type.optionKey() + "_indicator", true),
                    setting(prefix + "width", 100),
                    setting(prefix + "height", 7),
                    setting(prefix + "position_offset_x", offsetX),
                    setting(prefix + "position_offset_y", 10),
                    setting(prefix + "background_texture_path", PLACEHOLDER_BAR_BACKGROUND_IMAGE),
                    setting(prefix + "fill_texture_path", PLACEHOLDER_BAR_PROGRESS_IMAGE),
                    setting(prefix + "frame_color", WHITE),
                    setting(prefix + "low_usage_color", "#007F00"),
                    setting(prefix + "high_usage_color", "#FF7F00"),
                    setting(prefix + "text_color", WHITE),
                    setting(prefix + "text", type.defaultText()),
                    setting(prefix + "text_scale", 1.0F)
            ));
        }
        return Collections.unmodifiableMap(indicators);
    }

    /**
     * One option of the options file.
     *
     * @param defaultValue A {@link String}, {@link Integer}, {@link Float} or {@link Boolean}.
     */
    public record Setting<T>(@NotNull String key, @NotNull T defaultValue) {
    }

    /**
     * An image element of the early window.
     *
     * @param hidden {@code null} for elements that can't get hidden.
     */
    public record ImageSettings(Setting<String> texturePath, Setting<Integer> width, Setting<Integer> height, Setting<Integer> offsetX, Setting<Integer> offsetY, Setting<Boolean> hidden) {
    }

    public record BarSettings(Setting<String> backgroundTexturePath, Setting<String> progressTexturePath, Setting<Integer> width, Setting<Integer> height, Setting<Integer> offsetX, Setting<Integer> offsetY, Setting<Boolean> hidden, Setting<String> frameColor, Setting<String> fillColor, Setting<Boolean> showText, Setting<String> text, Setting<String> textColor, Setting<Float> textScale) {
    }

    public record LoggerSettings(Setting<Boolean> hidden, Setting<String> textColor, Setting<Integer> offsetX, Setting<Integer> offsetY, Setting<Float> textScale) {
    }

    public record UsageIndicatorSettings(Setting<Boolean> hidden, Setting<Integer> width, Setting<Integer> height, Setting<Integer> offsetX, Setting<Integer> offsetY, Setting<String> backgroundTexturePath, Setting<String> fillTexturePath, Setting<String> frameColor, Setting<String> lowUsageColor, Setting<String> highUsageColor, Setting<String> textColor, Setting<String> text, Setting<Float> textScale) {
    }

}
