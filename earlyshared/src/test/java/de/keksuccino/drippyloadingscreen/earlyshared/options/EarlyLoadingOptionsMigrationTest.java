package de.keksuccino.drippyloadingscreen.earlyshared.options;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsMigration.LegacyReference;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyLoadingOptionsMigrationTest {

    private static final LegacyReference DEFAULT_REFERENCE = new LegacyReference(854, 480);

    @TempDir
    Path configDirectory;

    /** The early loading layout options of Drippy versions before the layout version existed, with their defaults. */
    private static Map<String, String> legacyDefaults() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_logo_width", "480");
        values.put("early_loading_logo_height", "120");
        values.put("early_loading_logo_position_offset_x", "0");
        values.put("early_loading_logo_position_offset_y", "-50");
        values.put("early_loading_bar_width", "400");
        values.put("early_loading_bar_height", "40");
        values.put("early_loading_bar_position_offset_x", "0");
        values.put("early_loading_bar_position_offset_y", "50");
        values.put("early_loading_top_left_watermark_width", "100");
        values.put("early_loading_top_left_watermark_height", "100");
        values.put("early_loading_cpu_indicator_width", "200");
        values.put("early_loading_cpu_indicator_height", "12");
        values.put("early_loading_cpu_indicator_position_offset_x", "110");
        values.put("early_loading_cpu_indicator_position_offset_y", "24");
        values.put("early_loading_window_title", "My Pack");
        return values;
    }

    @Test
    void onlyOptionsOfOldVersionsAreLegacy() {
        assertTrue(EarlyLoadingOptionsMigration.isLegacy(legacyDefaults()));
        Map<String, String> current = legacyDefaults();
        current.put("early_loading_layout_version", "2");
        assertFalse(EarlyLoadingOptionsMigration.isLegacy(current));
        assertFalse(EarlyLoadingOptionsMigration.isLegacy(Map.of()), "new installs have no early loading options yet");
    }

    @Test
    void defaultLayoutsBecomeMinecraftsLayout() {
        Map<String, String> migrated = EarlyLoadingOptionsMigration.migrate(legacyDefaults(), DEFAULT_REFERENCE);
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(migrated);
        assertEquals(EarlyLoadingOptionsParser.parse(Map.of()).logo(), options.logo());
        assertEquals(EarlyLoadingOptionsParser.parse(Map.of()).bar(), options.bar());
        assertEquals(EarlyLoadingOptionsParser.parse(Map.of()).usageIndicators(), options.usageIndicators());
        assertEquals("2", migrated.get("early_loading_layout_version"));
        assertEquals("My Pack", migrated.get("early_loading_window_title"), "other options stay as they are");
    }

    @Test
    void customElementsKeepTheirSpotAtTheReferenceSize() {
        Map<String, String> values = legacyDefaults();
        // A bar of 600x20 reference pixels, centered at (427, 330) of the 854x480 reference window
        values.put("early_loading_bar_width", "600");
        values.put("early_loading_bar_height", "20");
        values.put("early_loading_top_left_watermark_width", "200");
        values.put("early_loading_top_left_watermark_position_offset_x", "-10");
        values.put("early_loading_cpu_indicator_width", "400");
        values.put("early_loading_logger_position_offset_y", "-31");
        Map<String, String> migrated = EarlyLoadingOptionsMigration.migrate(values, DEFAULT_REFERENCE);
        // The reference window has GUI scale 2, so the bar becomes 300x10 GUI pixels around (213.5, 165)
        assertEquals("300", migrated.get("early_loading_bar_width"));
        assertEquals("10", migrated.get("early_loading_bar_height"));
        assertEquals("1", migrated.get("early_loading_bar_position_offset_x"));
        assertEquals("-34", migrated.get("early_loading_bar_position_offset_y"));
        assertEquals("100", migrated.get("early_loading_top_left_watermark_width"));
        assertEquals("-5", migrated.get("early_loading_top_left_watermark_position_offset_x"));
        assertEquals("200", migrated.get("early_loading_cpu_indicator_width"));
        assertEquals("6", migrated.get("early_loading_cpu_indicator_height"));
        assertEquals("55", migrated.get("early_loading_cpu_indicator_position_offset_x"));
        assertEquals("12", migrated.get("early_loading_cpu_indicator_position_offset_y"));
        assertEquals("-15", migrated.get("early_loading_logger_position_offset_y"));
        // The logo still had its defaults
        assertEquals("-1", migrated.get("early_loading_logo_width"));
    }

    @Test
    void findsTheReferenceSizeOfTheOldLayout() throws IOException {
        Files.writeString(this.configDirectory.resolve("fml.toml"), "earlyWindowControl = true\nearlyWindowWidth = 1280\nearlyWindowHeight = 720\n", StandardCharsets.UTF_8);
        assertEquals(new LegacyReference(1280, 720), LegacyReference.resolve(this.configDirectory, Map.of()));

        Path drippyDirectory = Files.createDirectories(this.configDirectory.resolve("drippyloadingscreen"));
        Files.write(drippyDirectory.resolve(EarlyLoadingOptionsMigration.LEGACY_REFERENCE_FILE), List.of("width=1000", "height=600"), StandardCharsets.UTF_8);
        assertEquals(new LegacyReference(1000, 600), LegacyReference.resolve(this.configDirectory, Map.of()), "the size the early window really used wins");

        assertEquals(new LegacyReference(900, 600), LegacyReference.resolve(this.configDirectory, Map.of("early_loading_window_width", "900")), "Drippy's own window size wins");
        assertEquals(DEFAULT_REFERENCE, LegacyReference.resolve(this.configDirectory.resolve("missing"), Map.of()));
    }

    @Test
    void theEarlyWindowMigratesOldOptionsFilesInMemory() throws IOException {
        Path drippyDirectory = Files.createDirectories(this.configDirectory.resolve("drippyloadingscreen"));
        Files.write(drippyDirectory.resolve("options.txt"), List.of(
                "##[early_loading]",
                "I:early_loading_logo_width = '480';",
                "I:early_loading_logo_height = '120';",
                "I:early_loading_logo_position_offset_y = '-50';",
                "I:early_loading_bar_width = '600';",
                "I:early_loading_bar_height = '20';",
                "I:early_loading_bar_position_offset_y = '50';"
        ), StandardCharsets.UTF_8);
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.load(this.configDirectory);
        assertEquals(300, options.bar().width());
        assertEquals(-34, options.bar().offsetY());
        assertEquals(EarlyLoadingSettings.VANILLA_SIZE, options.logo().width());
    }

}
