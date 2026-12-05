package de.keksuccino.drippyloadingscreen.earlywindow.window.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.UsageIndicatorType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyLoadingOptionsLoaderTest {

    @TempDir
    Path configDirectory;

    private EarlyLoadingOptions load(String... lines) throws IOException {
        Path optionsFile = this.configDirectory.resolve("drippyloadingscreen").resolve("options.txt");
        Files.createDirectories(optionsFile.getParent());
        Files.write(optionsFile, java.util.List.of(lines), StandardCharsets.UTF_8);
        return new EarlyLoadingOptionsLoader(this.configDirectory).load();
    }

    @Test
    void usesIndicatorDefaultsWithoutOptionsFile() {
        EarlyLoadingOptions options = new EarlyLoadingOptionsLoader(this.configDirectory).load();
        assertEquals(UsageIndicatorOptions.defaults(UsageIndicatorType.CPU), options.cpuIndicator());
        assertEquals(UsageIndicatorOptions.defaults(UsageIndicatorType.MEMORY), options.memoryIndicator());
        assertTrue(options.cpuIndicator().hidden(), "indicators are hidden by default");
    }

    @Test
    void parsesIndicatorOptions() throws IOException {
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
        UsageIndicatorOptions memory = options.memoryIndicator();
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
        assertEquals(UsageIndicatorOptions.defaults(UsageIndicatorType.CPU), options.cpuIndicator(), "the other indicator keeps its defaults");
    }

    @Test
    void keepsAnEmptyText() throws IOException {
        EarlyLoadingOptions options = load("S:early_loading_cpu_indicator_text = '';");
        assertEquals("", options.cpuIndicator().text());
    }

    @Test
    void ignoresPlaceholderTextures() throws IOException {
        EarlyLoadingOptions options = load(
                "S:early_loading_cpu_indicator_background_texture_path = '/config/fancymenu/assets/some_bar_background_image.png';",
                "S:early_loading_cpu_indicator_fill_texture_path = '/config/fancymenu/assets/some_bar_progress_image.png';"
        );
        assertNull(options.cpuIndicator().backgroundTexturePath());
        assertNull(options.cpuIndicator().fillTexturePath());
    }

    @Test
    void fallsBackToDefaultsForInvalidValues() throws IOException {
        EarlyLoadingOptions options = load(
                "S:early_loading_cpu_indicator_frame_color = 'not a color';",
                "S:early_loading_cpu_indicator_low_usage_color = '#12345';",
                "S:early_loading_cpu_indicator_high_usage_color = '#-12345';",
                "I:early_loading_cpu_indicator_width = 'wide';",
                "F:early_loading_cpu_indicator_text_scale = 'NaN';"
        );
        UsageIndicatorOptions defaults = UsageIndicatorOptions.defaults(UsageIndicatorType.CPU);
        UsageIndicatorOptions cpu = options.cpuIndicator();
        assertEquals(defaults.frameColor(), cpu.frameColor());
        assertEquals(defaults.lowUsageColor(), cpu.lowUsageColor());
        assertEquals(defaults.highUsageColor(), cpu.highUsageColor());
        assertEquals(defaults.width(), cpu.width());
        assertEquals(defaults.textScale(), cpu.textScale());
    }

    @Test
    void clampsSizeAndTextScale() throws IOException {
        EarlyLoadingOptions options = load(
                "I:early_loading_cpu_indicator_width = '1';",
                "I:early_loading_cpu_indicator_height = '-5';",
                "F:early_loading_cpu_indicator_text_scale = '50';"
        );
        assertEquals(UsageIndicatorOptions.MIN_WIDTH, options.cpuIndicator().width());
        assertEquals(UsageIndicatorOptions.MIN_HEIGHT, options.cpuIndicator().height());
        assertEquals(UsageIndicatorOptions.MAX_TEXT_SCALE, options.cpuIndicator().textScale());
    }

    @Test
    void parsesColorsLikeFancyMenu() {
        assertEquals(0xFFFF7F00, EarlyLoadingOptionsLoader.parseColor("#FF7F00", 0));
        assertEquals(0x80FF7F00, EarlyLoadingOptionsLoader.parseColor("#FF7F0080", 0));
        assertEquals(0xFF00FF00, EarlyLoadingOptionsLoader.parseColor(" #00 FF 00 ", 0), "spaces get ignored");
        assertEquals(7, EarlyLoadingOptionsLoader.parseColor(null, 7));
        assertEquals(7, EarlyLoadingOptionsLoader.parseColor("#GGGGGG", 7));
    }

}
