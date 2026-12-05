package de.keksuccino.drippyloadingscreen.earlyloading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyloading.SystemUsageSampler.UsageSnapshot;
import de.keksuccino.fancymenu.util.AbstractOptions;
import de.keksuccino.konkrete.config.Config;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyLoadingUsageIndicatorTest {

    private static final long MB = 1024L * 1024L;
    private static final UsageSnapshot SNAPSHOT = new UsageSnapshot(0.426f, 512L * MB, 2048L * MB);

    @TempDir
    Path tempDirectory;

    @Test
    void resolvesPlaceholdersLikeTheEarlyWindow() {
        assertEquals("CPU: 43%", EarlyLoadingUsageIndicator.CPU.formatText("CPU: {usage}%", SNAPSHOT));
        assertEquals("Memory: 512/2048 MB (25%)", EarlyLoadingUsageIndicator.MEMORY.formatText("Memory: {used}/{max} MB ({usage}%)", SNAPSHOT));
        assertEquals("{used} {max}", EarlyLoadingUsageIndicator.CPU.formatText("{used} {max}", SNAPSHOT), "memory placeholders are memory-only");
        assertEquals("? ? ?", EarlyLoadingUsageIndicator.MEMORY.formatText("{usage} {used} {max}", UsageSnapshot.UNKNOWN));
        assertEquals("", EarlyLoadingUsageIndicator.CPU.formatText(null, SNAPSHOT));
    }

    @Test
    void reportsUsageOfTheMatchingResource() {
        assertEquals(0.426f, EarlyLoadingUsageIndicator.CPU.usage(SNAPSHOT), 0.0001f);
        assertEquals(0.25f, EarlyLoadingUsageIndicator.MEMORY.usage(SNAPSHOT), 0.0001f);
        assertTrue(EarlyLoadingUsageIndicator.CPU.usage(UsageSnapshot.UNKNOWN) < 0.0f);
    }

    @Test
    void replacesCharactersTheEarlyWindowFontCannotRender() {
        assertEquals("Speicher: ?ber", EarlyLoadingUsageIndicator.sanitizeText("Speicher: über"));
        assertEquals(128, EarlyLoadingUsageIndicator.sanitizeText("x".repeat(500)).length());
        assertEquals("", EarlyLoadingUsageIndicator.sanitizeText(null));
    }

    @Test
    void blendsFillColorFromLowToHighUsage() {
        assertEquals(0xC0807F00, EarlyLoadingUsageIndicator.lerpColor(0xFF007F00, 0x80FF7F00, 0.5f));
        assertEquals(0xFF000000, EarlyLoadingUsageIndicator.lerpColor(0xFF000000, 0xFFFFFFFF, -1.0f));
        EarlyLoadingUsageIndicator.Settings settings = createAccess("#007F00").read(null);
        assertEquals(0xFF007F00, settings.fillColor(0.0f));
        assertEquals(0xFFFF7F00, settings.fillColor(1.0f));
    }

    @Test
    void readsOptionsSanitizedLikeTheEarlyWindow() {
        EarlyLoadingUsageIndicator.OptionAccess access = createAccess("not a color");
        access.width().setValue(1);
        access.height().setValue(-3);
        access.textScale().setValue(50.0F);
        access.textColor().setValue("#FFFFFF80");
        EarlyLoadingUsageIndicator.Settings settings = access.read(null);
        assertTrue(settings.hidden());
        assertEquals(EarlyLoadingUsageIndicator.MIN_WIDTH, settings.width());
        assertEquals(EarlyLoadingUsageIndicator.MIN_HEIGHT, settings.height());
        assertEquals(EarlyLoadingUsageIndicator.MAX_TEXT_SCALE, settings.textScale());
        assertEquals(0xFF007F00, settings.lowUsageColor(), "invalid colors fall back to the option's default color");
        assertEquals(0x80FFFFFF, settings.textColor(), "alpha is the last byte of the HEX color");
    }

    @Test
    void showsColorPreviewInsteadOfTheSavedColor() {
        EarlyLoadingUsageIndicator.OptionAccess access = createAccess("#007F00");
        EarlyLoadingUsageIndicator.ColorPreview preview = new EarlyLoadingUsageIndicator.ColorPreview(access.frameColor(), "#123456");
        EarlyLoadingUsageIndicator.Settings settings = access.read(preview);
        assertEquals(0xFF123456, settings.frameColor());
        assertEquals(0xFF007F00, settings.lowUsageColor(), "the preview only affects its own option");
        assertEquals("#FFFFFF", access.frameColor().getValue(), "previews never get saved");
    }

    @Test
    void readsAnEmptyTextAsNoText() {
        EarlyLoadingUsageIndicator.OptionAccess access = createAccess("#007F00");
        access.text().setValue("");
        assertEquals("", access.read(null).text());
    }

    /**
     * Builds the options of one indicator on a temporary options file, with the same defaults as Drippy's real options.
     */
    private EarlyLoadingUsageIndicator.OptionAccess createAccess(String lowUsageColor) {
        Config config = new Config(this.tempDirectory.resolve("options.txt").toString());
        String category = "early_loading";
        EarlyLoadingUsageIndicator.OptionAccess access = new EarlyLoadingUsageIndicator.OptionAccess(
                new AbstractOptions.Option<>(config, "hide", true, category),
                new AbstractOptions.Option<>(config, "width", 200, category),
                new AbstractOptions.Option<>(config, "height", 12, category),
                new AbstractOptions.Option<>(config, "offset_x", 110, category),
                new AbstractOptions.Option<>(config, "offset_y", 10, category),
                new AbstractOptions.Option<>(config, "background", "", category),
                new AbstractOptions.Option<>(config, "fill", "", category),
                new AbstractOptions.Option<>(config, "frame_color", "#FFFFFF", category),
                new AbstractOptions.Option<>(config, "low_usage_color", "#007F00", category),
                new AbstractOptions.Option<>(config, "high_usage_color", "#FF7F00", category),
                new AbstractOptions.Option<>(config, "text_color", "#FFFFFF", category),
                new AbstractOptions.Option<>(config, "text", "CPU: {usage}%", category),
                new AbstractOptions.Option<>(config, "text_scale", 1.0F, category)
        );
        config.syncConfig();
        access.lowUsageColor().setValue(lowUsageColor);
        return access;
    }

}
