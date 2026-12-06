package de.keksuccino.drippyloadingscreen;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsMigration;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings.Setting;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.fancymenu.util.AbstractOptions;
import de.keksuccino.konkrete.config.Config;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class Options extends AbstractOptions {

    private static final Logger LOGGER = LogManager.getLogger();

    private final Path optionsFile = DrippyLoadingScreen.MOD_DIR.toPath().resolve(EarlyLoadingOptionsParser.OPTIONS_FILE_NAME);
    protected final Config config = new Config(this.optionsFile.toAbsolutePath().toString().replace("\\", "/"));
    // Needs to get created before the early loading options, because they register themselves in it
    private final Map<String, Option<?>> earlyLoadingOptions = new LinkedHashMap<>();

    public final Option<Boolean> allowUniversalLayouts = new Option<>(config, "allow_universal_layouts", false, "general");
    public final Option<Boolean> earlyFadeOutElements = new Option<>(config, "early_fade_out_elements", true, "general");
    public final Option<Boolean> waitForTexturesInLoading = new Option<>(config, "wait_for_textures_in_loading", true, "general");
    public final Option<Boolean> fadeInOutLoadingScreen = new Option<>(config, "fade_out_loading_screen", true, "general");

    // Options of the early loading screen. The early window reads them from the options file before Drippy runs, see EarlyLoadingSettings.
    public final Option<Integer> earlyLoadingLayoutVersion = early(EarlyLoadingSettings.LAYOUT_VERSION);
    public final Option<String> earlyLoadingWindowTitle = early(EarlyLoadingSettings.WINDOW_TITLE);
    public final Option<Integer> earlyLoadingWindowWidth = early(EarlyLoadingSettings.WINDOW_WIDTH);
    public final Option<Integer> earlyLoadingWindowHeight = early(EarlyLoadingSettings.WINDOW_HEIGHT);
    public final Option<String> earlyLoadingBackgroundTexturePath = early(EarlyLoadingSettings.BACKGROUND_TEXTURE_PATH);
    public final Option<Boolean> earlyLoadingBackgroundPreserveAspectRatio = early(EarlyLoadingSettings.BACKGROUND_PRESERVE_ASPECT_RATIO);
    public final Option<String> earlyLoadingBackgroundColor = early(EarlyLoadingSettings.BACKGROUND_COLOR);
    public final EarlyImageOptions earlyLoadingLogo = earlyImage(EarlyLoadingSettings.LOGO);
    public final EarlyBarOptions earlyLoadingBar = earlyBar(EarlyLoadingSettings.BAR);
    public final Map<WatermarkCorner, EarlyImageOptions> earlyLoadingWatermarks = earlyWatermarks();
    public final EarlyLoggerOptions earlyLoadingLogger = earlyLogger(EarlyLoadingSettings.LOGGER);
    public final Map<UsageIndicatorType, EarlyUsageIndicatorOptions> earlyLoadingUsageIndicators = earlyUsageIndicators();

    public Options() {
        // Konkrete adds missing options with their defaults when it syncs, so the file has to get checked for options of older Drippy versions before
        Map<String, String> fileValues = EarlyLoadingOptionsParser.readValues(this.optionsFile);
        this.config.syncConfig();
        this.config.clearUnusedValues();
        if (EarlyLoadingOptionsMigration.isLegacy(fileValues)) {
            migrateEarlyLoadingOptions(fileValues);
        }
    }

    /**
     * Converts the early loading options of older Drippy versions to the current layout, see {@link EarlyLoadingOptionsMigration}.
     */
    private void migrateEarlyLoadingOptions(@NotNull Map<String, String> fileValues) {
        Path configDirectory = DrippyLoadingScreen.MOD_DIR.toPath().getParent();
        Map<String, String> migrated = EarlyLoadingOptionsMigration.migrate(fileValues, EarlyLoadingOptionsMigration.LegacyReference.resolve(configDirectory, fileValues));
        migrated.forEach(this::setEarlyLoadingValue);
        try {
            // The early window stored its window size there for the old layout, which nothing needs anymore
            Files.deleteIfExists(DrippyLoadingScreen.MOD_DIR.toPath().resolve(EarlyLoadingOptionsMigration.LEGACY_REFERENCE_FILE));
        } catch (IOException ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to delete the old early window reference size file", ex);
        }
    }

    /**
     * Sets an early loading option from its value as text, like the options file has it. Does nothing if the key is no early loading option,
     * the value is invalid or the option already has the value. Every change rewrites the options file.
     */
    public void setEarlyLoadingValue(@NotNull String key, @NotNull String value) {
        Option<?> option = this.earlyLoadingOptions.get(key);
        if (option == null || value.equals(String.valueOf(option.getValue()))) {
            return;
        }
        Object defaultValue = option.getDefaultValue();
        try {
            if (defaultValue instanceof Integer) {
                castOption(option, Integer.class).setValue(Integer.parseInt(value.trim()));
            } else if (defaultValue instanceof Float) {
                castOption(option, Float.class).setValue(Float.parseFloat(value.trim()));
            } else if (defaultValue instanceof Boolean) {
                castOption(option, Boolean.class).setValue(Boolean.parseBoolean(value.trim()));
            } else if (defaultValue instanceof String) {
                castOption(option, String.class).setValue(value);
            }
        } catch (NumberFormatException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Ignoring invalid value '{}' for early loading option {}", value, key);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Option<T> castOption(Option<?> option, Class<T> type) {
        return (Option<T>) option;
    }

    @NotNull
    public EarlyImageOptions earlyLoadingWatermark(@NotNull WatermarkCorner corner) {
        return this.earlyLoadingWatermarks.get(corner);
    }

    @NotNull
    public EarlyUsageIndicatorOptions earlyLoadingUsageIndicator(@NotNull UsageIndicatorType type) {
        return this.earlyLoadingUsageIndicators.get(type);
    }

    /**
     * The current values of all early loading options by key, as text, like the early window reads them from the options file.
     *
     * @param overrides Values to use instead of the saved values of their options, by key, or {@code null}.
     */
    @NotNull
    public Map<String, String> getEarlyLoadingValues(@Nullable Map<String, String> overrides) {
        Map<String, String> values = new LinkedHashMap<>();
        this.earlyLoadingOptions.forEach((key, option) -> values.put(key, String.valueOf(option.getValue())));
        if (overrides != null) {
            overrides.forEach((key, value) -> {
                if (values.containsKey(key)) {
                    values.put(key, value);
                }
            });
        }
        return values;
    }

    private <T> Option<T> early(@NotNull Setting<T> setting) {
        Option<T> option = new Option<>(this.config, setting.key(), setting.defaultValue(), "early_loading");
        this.earlyLoadingOptions.put(setting.key(), option);
        return option;
    }

    private EarlyImageOptions earlyImage(@NotNull EarlyLoadingSettings.ImageSettings settings) {
        return new EarlyImageOptions(early(settings.texturePath()), early(settings.width()), early(settings.height()), early(settings.offsetX()), early(settings.offsetY()),
                (settings.hidden() != null) ? early(settings.hidden()) : null);
    }

    private EarlyBarOptions earlyBar(@NotNull EarlyLoadingSettings.BarSettings settings) {
        return new EarlyBarOptions(early(settings.backgroundTexturePath()), early(settings.progressTexturePath()), early(settings.width()), early(settings.height()),
                early(settings.offsetX()), early(settings.offsetY()), early(settings.hidden()), early(settings.frameColor()), early(settings.fillColor()),
                early(settings.showText()), early(settings.text()), early(settings.textColor()), early(settings.textScale()));
    }

    private Map<WatermarkCorner, EarlyImageOptions> earlyWatermarks() {
        EnumMap<WatermarkCorner, EarlyImageOptions> watermarks = new EnumMap<>(WatermarkCorner.class);
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            watermarks.put(corner, earlyImage(EarlyLoadingSettings.watermark(corner)));
        }
        return Collections.unmodifiableMap(watermarks);
    }

    private EarlyLoggerOptions earlyLogger(@NotNull EarlyLoadingSettings.LoggerSettings settings) {
        return new EarlyLoggerOptions(early(settings.hidden()), early(settings.textColor()), early(settings.offsetX()), early(settings.offsetY()), early(settings.textScale()));
    }

    private Map<UsageIndicatorType, EarlyUsageIndicatorOptions> earlyUsageIndicators() {
        EnumMap<UsageIndicatorType, EarlyUsageIndicatorOptions> indicators = new EnumMap<>(UsageIndicatorType.class);
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingSettings.UsageIndicatorSettings settings = EarlyLoadingSettings.usageIndicator(type);
            indicators.put(type, new EarlyUsageIndicatorOptions(early(settings.hidden()), early(settings.width()), early(settings.height()), early(settings.offsetX()),
                    early(settings.offsetY()), early(settings.backgroundTexturePath()), early(settings.fillTexturePath()), early(settings.frameColor()),
                    early(settings.lowUsageColor()), early(settings.highUsageColor()), early(settings.textColor()), early(settings.text()), early(settings.textScale())));
        }
        return Collections.unmodifiableMap(indicators);
    }

    /**
     * @param hidden {@code null} for elements that can't get hidden.
     */
    public record EarlyImageOptions(Option<String> texturePath, Option<Integer> width, Option<Integer> height, Option<Integer> offsetX, Option<Integer> offsetY, @Nullable Option<Boolean> hidden) {
    }

    public record EarlyBarOptions(Option<String> backgroundTexturePath, Option<String> progressTexturePath, Option<Integer> width, Option<Integer> height, Option<Integer> offsetX, Option<Integer> offsetY, Option<Boolean> hidden, Option<String> frameColor, Option<String> fillColor, Option<Boolean> showText, Option<String> text, Option<String> textColor, Option<Float> textScale) {
    }

    public record EarlyLoggerOptions(Option<Boolean> hidden, Option<String> textColor, Option<Integer> offsetX, Option<Integer> offsetY, Option<Float> textScale) {
    }

    public record EarlyUsageIndicatorOptions(Option<Boolean> hidden, Option<Integer> width, Option<Integer> height, Option<Integer> offsetX, Option<Integer> offsetY, Option<String> backgroundTexturePath, Option<String> fillTexturePath, Option<String> frameColor, Option<String> lowUsageColor, Option<String> highUsageColor, Option<String> textColor, Option<String> text, Option<Float> textScale) {
    }

}
