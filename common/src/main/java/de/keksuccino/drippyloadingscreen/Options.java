package de.keksuccino.drippyloadingscreen;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings.Setting;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.fancymenu.util.AbstractOptions;
import de.keksuccino.konkrete.config.Config;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class Options extends AbstractOptions {

    protected final Config config = new Config(DrippyLoadingScreen.MOD_DIR.getAbsolutePath().replace("\\", "/") + "/options.txt");
    // Needs to get created before the early loading options, because they register themselves in it
    private final Map<String, Option<?>> earlyLoadingOptions = new LinkedHashMap<>();

    public final Option<Boolean> allowUniversalLayouts = new Option<>(config, "allow_universal_layouts", false, "general");
    public final Option<Boolean> earlyFadeOutElements = new Option<>(config, "early_fade_out_elements", true, "general");
    public final Option<Boolean> waitForTexturesInLoading = new Option<>(config, "wait_for_textures_in_loading", true, "general");
    public final Option<Boolean> fadeInOutLoadingScreen = new Option<>(config, "fade_out_loading_screen", true, "general");

    // Options of the early loading screen. The early window reads them from the options file before Drippy runs, see EarlyLoadingSettings.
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
        this.config.syncConfig();
        this.config.clearUnusedValues();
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
     * @param overrideKey Key of an option to show the given value for instead of its saved one, or {@code null}.
     */
    @NotNull
    public Map<String, String> getEarlyLoadingValues(@Nullable String overrideKey, @Nullable String overrideValue) {
        Map<String, String> values = new LinkedHashMap<>();
        this.earlyLoadingOptions.forEach((key, option) -> values.put(key, String.valueOf(option.getValue())));
        if (overrideKey != null && overrideValue != null) {
            values.put(overrideKey, overrideValue);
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
        return new EarlyLoggerOptions(early(settings.hidden()), early(settings.textColor()), early(settings.offsetX()), early(settings.offsetY()));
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

    public record EarlyLoggerOptions(Option<Boolean> hidden, Option<String> textColor, Option<Integer> offsetX, Option<Integer> offsetY) {
    }

    public record EarlyUsageIndicatorOptions(Option<Boolean> hidden, Option<Integer> width, Option<Integer> height, Option<Integer> offsetX, Option<Integer> offsetY, Option<String> backgroundTexturePath, Option<String> fillTexturePath, Option<String> frameColor, Option<String> lowUsageColor, Option<String> highUsageColor, Option<String> textColor, Option<String> text, Option<Float> textScale) {
    }

}
