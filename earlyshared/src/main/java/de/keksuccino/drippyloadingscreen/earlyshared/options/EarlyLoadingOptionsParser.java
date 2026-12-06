package de.keksuccino.drippyloadingscreen.earlyshared.options;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.BarOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.ImageOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.LoggerOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.UsageIndicatorOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings.Setting;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingMath;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Parses and sanitizes the early loading options. The early window reads them from Drippy's options file, before any Drippy or Minecraft code runs,
 * and the early loading editor passes the values of Drippy's {@code Options} class, so both interpret the options the exact same way.
 */
public final class EarlyLoadingOptionsParser {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String OPTIONS_FILE_NAME = "options.txt";
    private static final String SECTION_PREFIX = "##[";
    private static final String[] PLACEHOLDER_TEXTURE_VALUES = {
            EarlyLoadingSettings.PLACEHOLDER_IMAGE,
            EarlyLoadingSettings.PLACEHOLDER_BAR_BACKGROUND_IMAGE,
            EarlyLoadingSettings.PLACEHOLDER_BAR_PROGRESS_IMAGE
    };

    private EarlyLoadingOptionsParser() {
    }

    /**
     * Reads the early loading options from {@code <config directory>/drippyloadingscreen/options.txt}. Uses the defaults if the file can't be read.
     * Options of an older layout version get migrated in memory, because Drippy itself only migrates the file once it runs.
     */
    @NotNull
    public static EarlyLoadingOptions load(@NotNull Path configDirectory) {
        Path optionsFile = configDirectory.resolve("drippyloadingscreen").resolve(OPTIONS_FILE_NAME);
        Map<String, String> values = readValues(optionsFile);
        if (EarlyLoadingOptionsMigration.isLegacy(values)) {
            values = EarlyLoadingOptionsMigration.migrate(values, EarlyLoadingOptionsMigration.LegacyReference.resolve(configDirectory, values));
        }
        return parse(values);
    }

    /**
     * Reads all values of Drippy's options file by key, as text. Returns no values if the file doesn't exist or can't be read.
     */
    @NotNull
    public static Map<String, String> readValues(@NotNull Path optionsFile) {
        Map<String, String> values = new HashMap<>();
        if (!Files.isRegularFile(optionsFile)) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Early loading options file {} not found, using defaults", optionsFile);
            return values;
        }
        try {
            for (String rawLine : Files.readAllLines(optionsFile, StandardCharsets.UTF_8)) {
                parseLine(rawLine, values);
            }
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to read Drippy options from {}", optionsFile, ex);
            values.clear();
        }
        return values;
    }

    /**
     * @param values Option values by key, as text. Missing and invalid values fall back to their defaults.
     */
    @NotNull
    public static EarlyLoadingOptions parse(@NotNull Map<String, String> values) {
        EnumMap<WatermarkCorner, ImageOptions> watermarks = new EnumMap<>(WatermarkCorner.class);
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            watermarks.put(corner, parseImage(values, EarlyLoadingSettings.watermark(corner)));
        }
        EnumMap<UsageIndicatorType, UsageIndicatorOptions> usageIndicators = new EnumMap<>(UsageIndicatorType.class);
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            usageIndicators.put(type, parseUsageIndicator(values, EarlyLoadingSettings.usageIndicator(type)));
        }
        return new EarlyLoadingOptions(
                parseTitle(values, EarlyLoadingSettings.WINDOW_TITLE),
                parseInt(values, EarlyLoadingSettings.WINDOW_WIDTH),
                parseInt(values, EarlyLoadingSettings.WINDOW_HEIGHT),
                parseTexture(values, EarlyLoadingSettings.BACKGROUND_TEXTURE_PATH),
                parseBoolean(values, EarlyLoadingSettings.BACKGROUND_PRESERVE_ASPECT_RATIO),
                EarlyLoadingColors.parseOrNull(values.get(EarlyLoadingSettings.BACKGROUND_COLOR.key())),
                parseImage(values, EarlyLoadingSettings.LOGO),
                parseBar(values, EarlyLoadingSettings.BAR),
                Collections.unmodifiableMap(watermarks),
                parseLogger(values, EarlyLoadingSettings.LOGGER),
                Collections.unmodifiableMap(usageIndicators)
        );
    }

    private static ImageOptions parseImage(Map<String, String> values, EarlyLoadingSettings.ImageSettings settings) {
        return new ImageOptions(
                parseTexture(values, settings.texturePath()),
                parseSize(values, settings.width(), 1),
                parseSize(values, settings.height(), 1),
                parseInt(values, settings.offsetX()),
                parseInt(values, settings.offsetY()),
                (settings.hidden() != null) && parseBoolean(values, settings.hidden())
        );
    }

    private static BarOptions parseBar(Map<String, String> values, EarlyLoadingSettings.BarSettings settings) {
        return new BarOptions(
                parseTexture(values, settings.backgroundTexturePath()),
                parseTexture(values, settings.progressTexturePath()),
                parseSize(values, settings.width(), EarlyLoadingOptions.MIN_BAR_WIDTH),
                parseSize(values, settings.height(), EarlyLoadingOptions.MIN_BAR_HEIGHT),
                parseInt(values, settings.offsetX()),
                parseInt(values, settings.offsetY()),
                parseBoolean(values, settings.hidden()),
                parseColor(values, settings.frameColor()),
                parseColor(values, settings.fillColor()),
                parseBoolean(values, settings.showText()),
                parseText(values, settings.text()),
                parseColor(values, settings.textColor()),
                parseTextScale(values, settings.textScale())
        );
    }

    private static LoggerOptions parseLogger(Map<String, String> values, EarlyLoadingSettings.LoggerSettings settings) {
        return new LoggerOptions(
                parseBoolean(values, settings.hidden()),
                parseColor(values, settings.textColor()),
                parseInt(values, settings.offsetX()),
                parseInt(values, settings.offsetY()),
                parseTextScale(values, settings.textScale())
        );
    }

    private static UsageIndicatorOptions parseUsageIndicator(Map<String, String> values, EarlyLoadingSettings.UsageIndicatorSettings settings) {
        return new UsageIndicatorOptions(
                parseBoolean(values, settings.hidden()),
                Math.max(EarlyLoadingOptions.MIN_INDICATOR_WIDTH, parseInt(values, settings.width())),
                Math.max(EarlyLoadingOptions.MIN_INDICATOR_HEIGHT, parseInt(values, settings.height())),
                parseInt(values, settings.offsetX()),
                parseInt(values, settings.offsetY()),
                parseTexture(values, settings.backgroundTexturePath()),
                parseTexture(values, settings.fillTexturePath()),
                parseColor(values, settings.frameColor()),
                parseColor(values, settings.lowUsageColor()),
                parseColor(values, settings.highUsageColor()),
                parseColor(values, settings.textColor()),
                parseText(values, settings.text()),
                parseTextScale(values, settings.textScale())
        );
    }

    /**
     * Parses a line of the options file format of Konkrete, like {@code I:early_loading_logo_width = '480';}.
     */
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

    private static int parseInt(Map<String, String> values, Setting<Integer> setting) {
        String raw = values.get(setting.key());
        if (raw == null || raw.isBlank()) {
            return setting.defaultValue();
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return setting.defaultValue();
        }
    }

    /** Sizes of 0 or less mean the automatic size ({@link EarlyLoadingSettings#VANILLA_SIZE}), other sizes are at least the given minimum. */
    private static int parseSize(Map<String, String> values, Setting<Integer> setting, int min) {
        int size = parseInt(values, setting);
        return (size <= 0) ? EarlyLoadingSettings.VANILLA_SIZE : Math.max(min, size);
    }

    private static float parseTextScale(Map<String, String> values, Setting<Float> setting) {
        float scale = setting.defaultValue();
        String raw = values.get(setting.key());
        if (raw != null && !raw.isBlank()) {
            try {
                float parsed = Float.parseFloat(raw.trim());
                if (Float.isFinite(parsed)) {
                    scale = parsed;
                }
            } catch (NumberFormatException ignored) {
                // keeps the default scale
            }
        }
        return EarlyLoadingMath.clamp(scale, EarlyLoadingOptions.MIN_TEXT_SCALE, EarlyLoadingOptions.MAX_TEXT_SCALE);
    }

    private static boolean parseBoolean(Map<String, String> values, Setting<Boolean> setting) {
        String raw = values.get(setting.key());
        if (raw == null || raw.isBlank()) {
            return setting.defaultValue();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "false".equals(normalized)) {
            return Boolean.parseBoolean(normalized);
        }
        return setting.defaultValue();
    }

    /** Invalid colors fall back to the default color of the setting. */
    private static int parseColor(Map<String, String> values, Setting<String> setting) {
        return EarlyLoadingColors.parse(values.get(setting.key()), EarlyLoadingColors.parse(setting.defaultValue(), 0xFFFFFFFF));
    }

    /** Texts are kept as they are, even when empty, because an empty text means "no text". */
    @NotNull
    private static String parseText(Map<String, String> values, Setting<String> setting) {
        String raw = values.get(setting.key());
        return (raw != null) ? raw : setting.defaultValue();
    }

    @Nullable
    private static String parseTexture(Map<String, String> values, Setting<String> setting) {
        String raw = values.getOrDefault(setting.key(), setting.defaultValue());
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

    @NotNull
    private static String parseTitle(Map<String, String> values, Setting<String> setting) {
        String raw = values.get(setting.key());
        if (raw == null || raw.isBlank()) {
            return setting.defaultValue();
        }
        return raw.trim();
    }

}
