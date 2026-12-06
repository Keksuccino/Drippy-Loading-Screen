package de.keksuccino.drippyloadingscreen.earlyshared.options;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingGuiScale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts early loading options of layout version 1 to the current layout.<br><br>
 *
 * Version 1 had sizes and offsets in pixels of a reference window size (the window size of the mod loader's config, 854x480 by default) and scaled
 * everything with the window. The logo was anchored at 35% of the window height and the progress bar below the logo. The current layout uses GUI
 * pixels and Minecraft's loading screen positions. The migration rebuilds where version 1 put every element at the reference size and finds the
 * options that put the element at the same spot in the current layout, at the GUI scale Minecraft uses for that size. Elements that still had their
 * default values get the new defaults, which look like Minecraft's loading screen.
 */
public final class EarlyLoadingOptionsMigration {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The file the early window of layout version 1 stored its window size in. */
    public static final String LEGACY_REFERENCE_FILE = "early_window_reference.properties";
    static final int DEFAULT_REFERENCE_WIDTH = 854;
    static final int DEFAULT_REFERENCE_HEIGHT = 480;
    private static final Pattern FML_WIDTH = Pattern.compile("(?m)^\\s*earlyWindowWidth\\s*=\\s*(\\d+)");
    private static final Pattern FML_HEIGHT = Pattern.compile("(?m)^\\s*earlyWindowHeight\\s*=\\s*(\\d+)");

    // Layout constants and defaults of version 1
    private static final float LEGACY_LOGO_BASELINE = 0.35f;
    private static final int LEGACY_BAR_SPACING_BELOW_LOGO = 32;
    private static final int LEGACY_BAR_SPACING_WITHOUT_LOGO = 20;
    private static final int LEGACY_BAR_MIN_EDGE_DISTANCE = 10;
    private static final int LEGACY_MIN_BAR_WIDTH = 32;
    private static final int LEGACY_MIN_BAR_HEIGHT = 6;
    /** Size of the bundled Mojang Studios logo texture, which version 1 used when the logo size was 0. */
    private static final int LEGACY_BUNDLED_LOGO_SIZE = 512;
    private static final int[] LEGACY_LOGO_DEFAULTS = {480, 120, 0, -50};
    private static final int[] LEGACY_BAR_DEFAULTS = {400, 40, 0, 50};
    private static final int[] LEGACY_WATERMARK_DEFAULTS = {100, 100, 0, 0};
    private static final int LEGACY_INDICATOR_WIDTH = 200;
    private static final int LEGACY_INDICATOR_HEIGHT = 12;
    private static final int LEGACY_INDICATOR_OFFSET_X = 110;
    private static final int LEGACY_INDICATOR_OFFSET_Y = 24;

    private EarlyLoadingOptionsMigration() {
    }

    /**
     * If the values are early loading options of version 1. Options files of new installs don't have any early loading option yet, and
     * Drippy always writes the layout version with all other options.
     */
    public static boolean isLegacy(@NotNull Map<String, String> values) {
        return !values.containsKey(EarlyLoadingSettings.LAYOUT_VERSION.key()) && values.containsKey(EarlyLoadingSettings.LOGO.width().key());
    }

    /**
     * Converts the layout options of version 1 values. All other values stay as they are.
     *
     * @return All values, with the converted layout options and the current layout version.
     */
    @NotNull
    public static Map<String, String> migrate(@NotNull Map<String, String> values, @NotNull LegacyReference reference) {
        Map<String, String> migrated = new HashMap<>(values);
        int scale = EarlyLoadingGuiScale.calculate(reference.width(), reference.height(), EarlyLoadingGuiScale.AUTO, false);
        Converter converter = new Converter(values, migrated, reference, scale);
        converter.migrateLogoAndBar();
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            converter.migrateWatermark(EarlyLoadingSettings.watermark(corner));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            converter.migrateUsageIndicator(type, EarlyLoadingSettings.usageIndicator(type));
        }
        converter.migrateLogger(EarlyLoadingSettings.LOGGER);
        migrated.put(EarlyLoadingSettings.LAYOUT_VERSION.key(), Integer.toString(EarlyLoadingSettings.CURRENT_LAYOUT_VERSION));
        LOGGER.info("[DRIPPY LOADING SCREEN] Converted the early loading layout options to GUI pixels (reference window {}x{}, GUI scale {})", reference.width(), reference.height(), scale);
        return migrated;
    }

    /**
     * The window size the layout of version 1 got made for.
     */
    public record LegacyReference(int width, int height) {

        /**
         * Finds the reference size version 1 used: Drippy's own early window size options, then the size the early window stored the last time
         * it opened, then the early window size of the mod loader's config ({@code fml.toml}), then the default size.
         *
         * @param values The option values of version 1.
         */
        @NotNull
        public static LegacyReference resolve(@NotNull Path configDirectory, @NotNull Map<String, String> values) {
            int[] stored = readStoredReference(configDirectory.resolve("drippyloadingscreen").resolve(LEGACY_REFERENCE_FILE));
            int[] fml = readFmlWindowSize(configDirectory.resolve("fml.toml"));
            int width = firstPositive(parsePositiveInt(values.get(EarlyLoadingSettings.WINDOW_WIDTH.key())), stored[0], fml[0], DEFAULT_REFERENCE_WIDTH);
            int height = firstPositive(parsePositiveInt(values.get(EarlyLoadingSettings.WINDOW_HEIGHT.key())), stored[1], fml[1], DEFAULT_REFERENCE_HEIGHT);
            return new LegacyReference(width, height);
        }

        private static int[] readStoredReference(Path file) {
            if (!Files.isRegularFile(file)) {
                return new int[]{-1, -1};
            }
            Properties properties = new Properties();
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException | IllegalArgumentException ex) {
                LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read the old early window reference size {}", file, ex);
                return new int[]{-1, -1};
            }
            return new int[]{parsePositiveInt(properties.getProperty("width")), parsePositiveInt(properties.getProperty("height"))};
        }

        private static int[] readFmlWindowSize(Path file) {
            if (!Files.isRegularFile(file)) {
                return new int[]{-1, -1};
            }
            try {
                String toml = Files.readString(file, StandardCharsets.UTF_8);
                return new int[]{matchPositiveInt(FML_WIDTH, toml), matchPositiveInt(FML_HEIGHT, toml)};
            } catch (IOException ex) {
                LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read the early window size of the mod loader from {}", file, ex);
                return new int[]{-1, -1};
            }
        }

        private static int matchPositiveInt(Pattern pattern, String text) {
            Matcher matcher = pattern.matcher(text);
            return matcher.find() ? parsePositiveInt(matcher.group(1)) : -1;
        }

        private static int firstPositive(int... values) {
            for (int value : values) {
                if (value > 0) {
                    return value;
                }
            }
            return 1;
        }

    }

    /**
     * Converts the values of one options file.
     */
    private static final class Converter {

        private final Map<String, String> legacy;
        private final Map<String, String> migrated;
        private final int referenceWidth;
        private final int referenceHeight;
        private final int scale;
        private final int guiWidth;
        private final int guiHeight;

        private Converter(Map<String, String> legacy, Map<String, String> migrated, LegacyReference reference, int scale) {
            this.legacy = legacy;
            this.migrated = migrated;
            this.referenceWidth = reference.width();
            this.referenceHeight = reference.height();
            this.scale = scale;
            this.guiWidth = EarlyLoadingGuiScale.scaledSize(reference.width(), scale);
            this.guiHeight = EarlyLoadingGuiScale.scaledSize(reference.height(), scale);
        }

        void migrateLogoAndBar() {
            EarlyLoadingSettings.ImageSettings logo = EarlyLoadingSettings.LOGO;
            int[] logoValues = read(LEGACY_LOGO_DEFAULTS, logo.width(), logo.height(), logo.offsetX(), logo.offsetY());
            boolean logoHidden = Boolean.parseBoolean(this.legacy.get(logo.hidden().key()));
            boolean customLogo = isCustomTexture(this.legacy.get(logo.texturePath().key()));
            boolean logoSizeKnown = logoValues[0] > 0 && logoValues[1] > 0;
            // Version 1 used the size of the image for sizes of 0 or less, which is only known for the bundled Mojang Studios logo
            int logoWidth = logoSizeKnown ? logoValues[0] : (customLogo ? LEGACY_LOGO_DEFAULTS[0] : LEGACY_BUNDLED_LOGO_SIZE);
            int logoHeight = logoSizeKnown ? logoValues[1] : (customLogo ? LEGACY_LOGO_DEFAULTS[1] : LEGACY_BUNDLED_LOGO_SIZE);
            Rect legacyLogo = new Rect((this.referenceWidth - logoWidth) / 2.0f + logoValues[2], this.referenceHeight * LEGACY_LOGO_BASELINE + logoValues[3], logoWidth, logoHeight);
            if (isDefault(logoValues, LEGACY_LOGO_DEFAULTS)) {
                writeDefaults(logo.width(), logo.height(), logo.offsetX(), logo.offsetY());
            } else {
                Rect vanilla = EarlyLoadingLayout.vanillaLogo(this.guiWidth, this.guiHeight);
                int width = logoSizeKnown ? scaleSize(logoWidth) : (int) vanilla.width();
                int height = logoSizeKnown ? scaleSize(logoHeight) : (int) vanilla.height();
                writeCentered(legacyLogo, width, height, this.guiWidth / 2, this.guiHeight / 2, logo, logoSizeKnown);
            }

            EarlyLoadingSettings.BarSettings bar = EarlyLoadingSettings.BAR;
            int[] barValues = read(LEGACY_BAR_DEFAULTS, bar.width(), bar.height(), bar.offsetX(), bar.offsetY());
            if (isDefault(barValues, LEGACY_BAR_DEFAULTS)) {
                writeDefaults(bar.width(), bar.height(), bar.offsetX(), bar.offsetY());
                return;
            }
            float logoBottom = !logoHidden ? legacyLogo.bottom() : this.referenceHeight / 2.0f + logoValues[3];
            float barDefaultY = (logoBottom > 0.0f) ? logoBottom + LEGACY_BAR_SPACING_BELOW_LOGO : this.referenceHeight / 2.0f + LEGACY_BAR_SPACING_WITHOUT_LOGO;
            float barWidth = clamp(Math.max(LEGACY_MIN_BAR_WIDTH, barValues[0]), LEGACY_MIN_BAR_WIDTH, Math.max(LEGACY_MIN_BAR_WIDTH, this.referenceWidth - 40.0f));
            float barHeight = clamp(Math.max(LEGACY_MIN_BAR_HEIGHT, barValues[1]), LEGACY_MIN_BAR_HEIGHT, Math.max(LEGACY_MIN_BAR_HEIGHT, this.referenceHeight / 6.0f));
            float x = clamp((this.referenceWidth - barWidth) / 2.0f + barValues[2], LEGACY_BAR_MIN_EDGE_DISTANCE, Math.max(LEGACY_BAR_MIN_EDGE_DISTANCE, this.referenceWidth - barWidth - LEGACY_BAR_MIN_EDGE_DISTANCE));
            float y = clamp(barDefaultY + barValues[3], LEGACY_BAR_MIN_EDGE_DISTANCE, Math.max(LEGACY_BAR_MIN_EDGE_DISTANCE, this.referenceHeight - barHeight - LEGACY_BAR_MIN_EDGE_DISTANCE));
            int width = Math.max(EarlyLoadingOptions.MIN_BAR_WIDTH, scaleSize(barWidth));
            int height = Math.max(EarlyLoadingOptions.MIN_BAR_HEIGHT, scaleSize(barHeight));
            writeCentered(new Rect(x, y, barWidth, barHeight), width, height, this.guiWidth / 2, EarlyLoadingLayout.vanillaBarCenterY(this.guiHeight), bar.width(), bar.height(), bar.offsetX(), bar.offsetY(), true);
        }

        void migrateWatermark(EarlyLoadingSettings.ImageSettings watermark) {
            int[] values = read(LEGACY_WATERMARK_DEFAULTS, watermark.width(), watermark.height(), watermark.offsetX(), watermark.offsetY());
            if (isDefault(values, LEGACY_WATERMARK_DEFAULTS)) {
                writeDefaults(watermark.width(), watermark.height(), watermark.offsetX(), watermark.offsetY());
                return;
            }
            // Watermarks are anchored at their corner, so their offsets only change their unit
            write(watermark.width(), (values[0] > 0) ? scaleSize(values[0]) : EarlyLoadingSettings.VANILLA_SIZE);
            write(watermark.height(), (values[1] > 0) ? scaleSize(values[1]) : EarlyLoadingSettings.VANILLA_SIZE);
            write(watermark.offsetX(), scaleOffset(values[2]));
            write(watermark.offsetY(), scaleOffset(values[3]));
        }

        void migrateUsageIndicator(UsageIndicatorType type, EarlyLoadingSettings.UsageIndicatorSettings indicator) {
            int defaultOffsetX = (type == UsageIndicatorType.CPU) ? LEGACY_INDICATOR_OFFSET_X : -LEGACY_INDICATOR_OFFSET_X;
            int[] defaults = {LEGACY_INDICATOR_WIDTH, LEGACY_INDICATOR_HEIGHT, defaultOffsetX, LEGACY_INDICATOR_OFFSET_Y};
            int[] values = read(defaults, indicator.width(), indicator.height(), indicator.offsetX(), indicator.offsetY());
            if (isDefault(values, defaults)) {
                writeDefaults(indicator.width(), indicator.height(), indicator.offsetX(), indicator.offsetY());
                return;
            }
            // Indicators are anchored at the top center of the window, so their offsets only change their unit
            write(indicator.width(), Math.max(EarlyLoadingOptions.MIN_INDICATOR_WIDTH, scaleSize(values[0])));
            write(indicator.height(), Math.max(EarlyLoadingOptions.MIN_INDICATOR_HEIGHT, scaleSize(values[1])));
            write(indicator.offsetX(), scaleOffset(values[2]));
            write(indicator.offsetY(), scaleOffset(values[3]));
        }

        void migrateLogger(EarlyLoadingSettings.LoggerSettings logger) {
            int[] values = read(new int[]{0, 0}, logger.offsetX(), logger.offsetY());
            write(logger.offsetX(), scaleOffset(values[0]));
            write(logger.offsetY(), scaleOffset(values[1]));
        }

        private void writeCentered(Rect legacyRect, int width, int height, int anchorX, int anchorY, EarlyLoadingSettings.ImageSettings settings, boolean writeSize) {
            writeCentered(legacyRect, width, height, anchorX, anchorY, settings.width(), settings.height(), settings.offsetX(), settings.offsetY(), writeSize);
        }

        /**
         * Writes the options of an element that the current layout centers on an anchor point, so it has the same center as before.
         */
        private void writeCentered(Rect legacyRect, int width, int height, int anchorX, int anchorY, EarlyLoadingSettings.Setting<Integer> widthSetting,
                                   EarlyLoadingSettings.Setting<Integer> heightSetting, EarlyLoadingSettings.Setting<Integer> offsetXSetting, EarlyLoadingSettings.Setting<Integer> offsetYSetting, boolean writeSize) {
            int x = Math.round(legacyRect.centerX() / this.scale - width / 2.0f);
            int y = Math.round(legacyRect.centerY() / this.scale - height / 2.0f);
            write(widthSetting, writeSize ? width : EarlyLoadingSettings.VANILLA_SIZE);
            write(heightSetting, writeSize ? height : EarlyLoadingSettings.VANILLA_SIZE);
            write(offsetXSetting, x - anchorX + width / 2);
            write(offsetYSetting, y - anchorY + height / 2);
        }

        @SafeVarargs
        private void writeDefaults(EarlyLoadingSettings.Setting<Integer>... settings) {
            for (EarlyLoadingSettings.Setting<Integer> setting : settings) {
                write(setting, setting.defaultValue());
            }
        }

        private void write(EarlyLoadingSettings.Setting<Integer> setting, int value) {
            this.migrated.put(setting.key(), Integer.toString(value));
        }

        /**
         * Reads the version 1 values of the settings. Missing and invalid values get the version 1 defaults, which differ from the current defaults.
         */
        @SafeVarargs
        private int[] read(int[] legacyDefaults, EarlyLoadingSettings.Setting<Integer>... settings) {
            int[] values = new int[settings.length];
            for (int i = 0; i < settings.length; i++) {
                values[i] = legacyDefaults[i];
                String raw = this.legacy.get(settings[i].key());
                if (raw != null) {
                    try {
                        values[i] = Integer.parseInt(raw.trim());
                    } catch (NumberFormatException ignored) {
                        // keeps the default
                    }
                }
            }
            return values;
        }

        private int scaleSize(float legacySize) {
            return Math.max(1, Math.round(legacySize / this.scale));
        }

        private int scaleOffset(int legacyOffset) {
            return Math.round(legacyOffset / (float) this.scale);
        }

        private static boolean isDefault(int[] values, int[] defaults) {
            for (int i = 0; i < values.length; i++) {
                if (values[i] != defaults[i]) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isCustomTexture(@Nullable String path) {
            if (path == null || path.isBlank()) {
                return false;
            }
            String trimmed = path.trim();
            return !trimmed.equalsIgnoreCase(EarlyLoadingSettings.PLACEHOLDER_IMAGE);
        }

        private static float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(value, max));
        }

    }

    private static int parsePositiveInt(@Nullable String raw) {
        if (raw == null) {
            return -1;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return (value > 0) ? value : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

}
