package de.keksuccino.drippyloadingscreen.earlyshared.options;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.BarOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.UsageIndicatorOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyLoadingOptionsParserTest {

    private static final EarlyLoadingOptions DEFAULTS = EarlyLoadingOptionsParser.parse(Map.of());

    @TempDir
    Path configDirectory;

    private EarlyLoadingOptions load(String... lines) throws IOException {
        Path optionsFile = this.configDirectory.resolve("drippyloadingscreen").resolve("options.txt");
        Files.createDirectories(optionsFile.getParent());
        Files.write(optionsFile, List.of(lines), StandardCharsets.UTF_8);
        return EarlyLoadingOptionsParser.load(this.configDirectory);
    }

    @Test
    void everySettingHasItsOwnKey() {
        Set<String> keys = new HashSet<>();
        for (EarlyLoadingSettings.Setting<?> setting : EarlyLoadingSettings.all()) {
            assertTrue(keys.add(setting.key()), "duplicate key " + setting.key());
        }
    }

    @Test
    void usesDefaultsWithoutOptionsFile() {
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.load(this.configDirectory);
        assertEquals(DEFAULTS, options);
        assertTrue(options.usageIndicator(UsageIndicatorType.CPU).hidden(), "indicators are hidden by default");
        assertNull(options.logo().texturePath(), "the example image paths of the defaults mean no image");
        assertNull(options.customBackgroundColor(), "the background color follows Minecraft by default");
        assertFalse(options.bar().showText());
        assertEquals("Minecraft", options.windowTitle());
    }

    @Test
    void parsesOptionsFileOfKonkrete() throws IOException {
        EarlyLoadingOptions options = load(
                "##[early_loading]",
                "B:early_loading_hide_memory_indicator = 'false';",
                "I:early_loading_memory_indicator_width = '300';",
                "I:early_loading_memory_indicator_height = '20';",
                "I:early_loading_memory_indicator_position_offset_x = '-50';",
                "I:early_loading_memory_indicator_position_offset_y = '40';",
                "S:early_loading_memory_indicator_background_texture_path = '/config/fancymenu/assets/bar_bg.png';",
                "S:early_loading_memory_indicator_fill_texture_path = 'https://example.com/fill.png';",
                "S:early_loading_memory_indicator_frame_color = '#102030';",
                "S:early_loading_memory_indicator_low_usage_color = '#11223344';",
                "S:early_loading_memory_indicator_high_usage_color = 'AABBCC';",
                "S:early_loading_memory_indicator_text_color = '#FFFFFF80';",
                "S:early_loading_memory_indicator_text = 'RAM: {used}/{max} MB = {usage}%';",
                "F:early_loading_memory_indicator_text_scale = '1.5';"
        );
        UsageIndicatorOptions memory = options.usageIndicator(UsageIndicatorType.MEMORY);
        assertFalse(memory.hidden());
        assertEquals(300, memory.width());
        assertEquals(20, memory.height());
        assertEquals(-50, memory.offsetX());
        assertEquals(40, memory.offsetY());
        assertEquals("/config/fancymenu/assets/bar_bg.png", memory.backgroundTexturePath());
        assertEquals("https://example.com/fill.png", memory.fillTexturePath());
        assertEquals(0xFF102030, memory.frameColor());
        assertEquals(0x44112233, memory.lowUsageColor(), "alpha is the last byte, like in FancyMenu");
        assertEquals(0xFFAABBCC, memory.highUsageColor(), "the # is optional");
        assertEquals(0x80FFFFFF, memory.textColor());
        assertEquals("RAM: {used}/{max} MB = {usage}%", memory.text());
        assertEquals(1.5f, memory.textScale());
        assertEquals(DEFAULTS.usageIndicator(UsageIndicatorType.CPU), options.usageIndicator(UsageIndicatorType.CPU), "the other indicator keeps its defaults");
    }

    @Test
    void parsesValuesOfDrippysOptionsClass() {
        // The editor passes the values of Drippy's Options class, which are plain strings of their typed values
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(Map.of(
                "early_loading_bar_show_text", "true",
                "early_loading_bar_text", "Loading {progress}%",
                "early_loading_bar_text_scale", "2.0",
                "early_loading_bar_frame_color", "#112233",
                "early_loading_bar_fill_color", "#445566",
                "early_loading_bar_text_color", "#778899",
                "early_loading_logger_text_color", "#AABBCC",
                "early_loading_logger_position_offset_x", "15",
                "early_loading_logger_position_offset_y", "-20"
        ));
        BarOptions bar = options.bar();
        assertTrue(bar.showText());
        assertEquals("Loading {progress}%", bar.text());
        assertEquals(2.0f, bar.textScale());
        assertEquals(0xFF112233, bar.frameColor());
        assertEquals(0xFF445566, bar.fillColor());
        assertEquals(0xFF778899, bar.textColor());
        assertEquals(0xFFAABBCC, options.logger().textColor());
        assertEquals(15, options.logger().offsetX());
        assertEquals(-20, options.logger().offsetY());
    }

    @Test
    void backgroundColorFollowsMinecraftUnlessItIsCustom() {
        assertEquals(EarlyLoadingColors.MOJANG_RED, DEFAULTS.backgroundColor(false));
        assertEquals(EarlyLoadingColors.MOJANG_DARK, DEFAULTS.backgroundColor(true));
        EarlyLoadingOptions custom = EarlyLoadingOptionsParser.parse(Map.of("early_loading_background_color", "#123456"));
        assertEquals(0xFF123456, custom.backgroundColor(false));
        assertEquals(0xFF123456, custom.backgroundColor(true));
        EarlyLoadingOptions invalid = EarlyLoadingOptionsParser.parse(Map.of("early_loading_background_color", "red"));
        assertNull(invalid.customBackgroundColor(), "invalid colors follow Minecraft too");
    }

    @Test
    void keepsAnEmptyText() throws IOException {
        EarlyLoadingOptions options = load("S:early_loading_cpu_indicator_text = '';", "S:early_loading_bar_text = '';");
        assertEquals("", options.usageIndicator(UsageIndicatorType.CPU).text());
        assertEquals("", options.bar().text());
    }

    @Test
    void ignoresPlaceholderTextures() throws IOException {
        EarlyLoadingOptions options = load(
                "S:early_loading_cpu_indicator_background_texture_path = '/config/fancymenu/assets/some_bar_background_image.png';",
                "S:early_loading_cpu_indicator_fill_texture_path = '/config/fancymenu/assets/some_bar_progress_image.png';",
                "S:early_loading_logo_texture_path = '  ';"
        );
        assertNull(options.usageIndicator(UsageIndicatorType.CPU).backgroundTexturePath());
        assertNull(options.usageIndicator(UsageIndicatorType.CPU).fillTexturePath());
        assertNull(options.logo().texturePath());
    }

    @Test
    void fallsBackToDefaultsForInvalidValues() throws IOException {
        EarlyLoadingOptions options = load(
                "S:early_loading_cpu_indicator_frame_color = 'not a color';",
                "S:early_loading_cpu_indicator_low_usage_color = '#12345';",
                "S:early_loading_cpu_indicator_high_usage_color = '#-12345';",
                "I:early_loading_cpu_indicator_width = 'wide';",
                "F:early_loading_cpu_indicator_text_scale = 'NaN';",
                "S:early_loading_bar_fill_color = 'nope';",
                "B:early_loading_hide_logo = 'maybe';",
                "S:early_loading_window_title = '   ';"
        );
        UsageIndicatorOptions defaults = DEFAULTS.usageIndicator(UsageIndicatorType.CPU);
        UsageIndicatorOptions cpu = options.usageIndicator(UsageIndicatorType.CPU);
        assertEquals(defaults.frameColor(), cpu.frameColor());
        assertEquals(defaults.lowUsageColor(), cpu.lowUsageColor());
        assertEquals(defaults.highUsageColor(), cpu.highUsageColor());
        assertEquals(defaults.width(), cpu.width());
        assertEquals(defaults.textScale(), cpu.textScale());
        assertEquals(DEFAULTS.bar().fillColor(), options.bar().fillColor());
        assertFalse(options.logo().hidden());
        assertEquals("Minecraft", options.windowTitle());
    }

    @Test
    void clampsSizesAndTextScales() throws IOException {
        EarlyLoadingOptions options = load(
                "I:early_loading_cpu_indicator_width = '1';",
                "I:early_loading_cpu_indicator_height = '-5';",
                "F:early_loading_cpu_indicator_text_scale = '50';",
                "I:early_loading_bar_width = '3';",
                "I:early_loading_bar_height = '0';",
                "F:early_loading_bar_text_scale = '0.01';"
        );
        UsageIndicatorOptions cpu = options.usageIndicator(UsageIndicatorType.CPU);
        assertEquals(EarlyLoadingOptions.MIN_INDICATOR_WIDTH, cpu.width());
        assertEquals(EarlyLoadingOptions.MIN_INDICATOR_HEIGHT, cpu.height());
        assertEquals(EarlyLoadingOptions.MAX_TEXT_SCALE, cpu.textScale());
        assertEquals(EarlyLoadingOptions.MIN_BAR_WIDTH, options.bar().width());
        assertEquals(EarlyLoadingSettings.VANILLA_SIZE, options.bar().height(), "sizes of 0 or less mean the size of Minecraft's bar");
        assertEquals(EarlyLoadingOptions.MIN_TEXT_SCALE, options.bar().textScale());
    }

    @Test
    void readsEveryWatermarkCorner() throws IOException {
        EarlyLoadingOptions options = load(
                "S:early_loading_bottom_right_watermark_texture_path = 'config/fancymenu/assets/mark.png';",
                "I:early_loading_bottom_right_watermark_width = '64';",
                "I:early_loading_bottom_right_watermark_position_offset_x = '-8';"
        );
        EarlyLoadingOptions.ImageOptions watermark = options.watermark(WatermarkCorner.BOTTOM_RIGHT);
        assertEquals("config/fancymenu/assets/mark.png", watermark.texturePath());
        assertEquals(64, watermark.width());
        assertEquals(-8, watermark.offsetX());
        assertNull(options.watermark(WatermarkCorner.TOP_LEFT).texturePath());
    }

}
