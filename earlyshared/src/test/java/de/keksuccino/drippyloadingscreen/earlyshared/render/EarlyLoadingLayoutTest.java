package de.keksuccino.drippyloadingscreen.earlyshared.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Placement;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EarlyLoadingLayoutTest {

    private static final float DELTA = 0.001f;

    private static EarlyLoadingLayout layout(Map<String, String> values, Viewport viewport, EarlyLoadingTextures<TestTexture> textures) {
        return new EarlyLoadingLayout(EarlyLoadingOptionsParser.parse(values), viewport, textures);
    }

    private static EarlyLoadingTextures<TestTexture> texturesWithLogo() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setLogo(new TestTexture(256, 64), false);
        return textures;
    }

    @Test
    void scalesWithTheWindowRelativeToTheReferenceSize() {
        assertEquals(2.0f, new Viewport(1708, 960, 1708, 960, 854, 480).uiScale(), DELTA);
        assertEquals(1.0f, new Viewport(854, 960, 854, 960, 854, 480).uiScale(), DELTA, "the smaller side wins");
        assertEquals(0.1f, new Viewport(1, 1, 1, 1, 854, 480).uiScale(), DELTA, "the scale never gets smaller than 0.1");
    }

    @Test
    void pixelScaleMatchesMinecraftsGuiScale() {
        assertEquals(2.0f, new Viewport(854, 480, 854, 480, 854, 480).pixelScale(), DELTA);
        // Retina screens have two pixels per window unit, so a GUI pixel at GUI scale 4 is two window units big
        assertEquals(2.0f, new Viewport(854, 480, 1708, 960, 854, 480).pixelScale(), DELTA);
        assertEquals(1.0f, new Viewport(320, 240, 320, 240, 854, 480).pixelScale(), DELTA);
    }

    @Test
    void placesTheLogoAtTheBaselineWithScaledOffsets() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_logo_position_offset_x", "10");
        values.put("early_loading_logo_position_offset_y", "-20");
        EarlyLoadingLayout layout = layout(values, new Viewport(1708, 960, 1708, 960, 854, 480), texturesWithLogo());
        Rect logo = layout.logo();
        assertEquals(960.0f, logo.width(), DELTA);
        assertEquals(240.0f, logo.height(), DELTA);
        assertEquals((1708 - 960) / 2.0f + 20.0f, logo.x(), DELTA);
        assertEquals(960 * 0.35f - 40.0f, logo.y(), DELTA);
        assertTrue(layout.isLogoShown());
    }

    @Test
    void putsTheBarBelowTheLogo() {
        EarlyLoadingLayout layout = layout(Map.of(), new Viewport(854, 480, 854, 480, 854, 480), texturesWithLogo());
        assertEquals(layout.logo().bottom() + 32.0f + 50.0f, layout.bar().y(), DELTA);
    }

    @Test
    void movesTheBarToTheWindowCenterWithoutVisibleLogo() {
        EarlyLoadingLayout withoutImage = layout(Map.of(), new Viewport(854, 480, 854, 480, 854, 480), new EarlyLoadingTextures<>());
        EarlyLoadingLayout hidden = layout(Map.of("early_loading_hide_logo", "true"), new Viewport(854, 480, 854, 480, 854, 480), texturesWithLogo());
        float expectedY = 480 / 2.0f - 50.0f + 32.0f + 50.0f;
        assertFalse(withoutImage.isLogoShown());
        assertFalse(hidden.isLogoShown());
        assertEquals(expectedY, withoutImage.bar().y(), DELTA);
        assertEquals(expectedY, hidden.bar().y(), DELTA);
    }

    @Test
    void keepsTheBarInsideTheWindow() {
        EarlyLoadingLayout layout = layout(Map.of("early_loading_bar_position_offset_y", "5000", "early_loading_bar_width", "5000"), new Viewport(854, 480, 854, 480, 854, 480), texturesWithLogo());
        Rect bar = layout.bar();
        assertEquals(854 - 40.0f, bar.width(), DELTA);
        assertEquals(480 - bar.height() - 10.0f, bar.y(), DELTA);
    }

    @Test
    void anchorsWatermarksAtTheirCorners() {
        EarlyLoadingLayout layout = layout(Map.of("early_loading_bottom_right_watermark_position_offset_x", "-5"), new Viewport(854, 480, 854, 480, 854, 480), new EarlyLoadingTextures<>());
        Rect topLeft = layout.watermark(WatermarkCorner.TOP_LEFT);
        Rect bottomRight = layout.watermark(WatermarkCorner.BOTTOM_RIGHT);
        assertEquals(0.0f, topLeft.x(), DELTA);
        assertEquals(0.0f, topLeft.y(), DELTA);
        assertEquals(854 - 100 - 5.0f, bottomRight.x(), DELTA);
        assertEquals(480 - 100.0f, bottomRight.y(), DELTA);
    }

    @Test
    void placementsTurnElementsBackIntoTheirOptions() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_logo_position_offset_x", "12");
        values.put("early_loading_bar_position_offset_x", "-30");
        values.put("early_loading_bar_position_offset_y", "20");
        values.put("early_loading_top_right_watermark_position_offset_x", "-7");
        values.put("early_loading_top_right_watermark_position_offset_y", "9");
        values.put("early_loading_cpu_indicator_position_offset_y", "40");
        values.put("early_loading_logger_position_offset_x", "25");
        values.put("early_loading_logger_position_offset_y", "-15");
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(values);
        EarlyLoadingLayout layout = new EarlyLoadingLayout(options, new Viewport(1281, 720, 2562, 1440, 854, 480), texturesWithLogo());

        assertEquals(new Placement(480, 120, 12, -50), layout.logoPlacement(layout.logo()));
        assertEquals(new Placement(400, 40, -30, 20), layout.barPlacement(layout.bar()));
        assertEquals(new Placement(100, 100, -7, 9), layout.watermarkPlacement(WatermarkCorner.TOP_RIGHT, layout.watermark(WatermarkCorner.TOP_RIGHT)));
        assertEquals(new Placement(200, 12, 110, 40), layout.usageIndicatorPlacement(layout.usageIndicator(UsageIndicatorType.CPU)));
        float lineAreaHeight = EarlyLoadingLayout.LOGGER_MAX_VISIBLE_LINES * layout.loggerLineHeight();
        Rect logger = new Rect(layout.loggerX(), layout.loggerBottom() - lineAreaHeight, 50.0f, lineAreaHeight);
        assertEquals(new Placement(0, 0, 25, -15), layout.loggerPlacement(logger));
    }

    @Test
    void placementsOfMovedElementsKeepTheirSize() {
        EarlyLoadingLayout layout = layout(Map.of(), new Viewport(854, 480, 854, 480, 854, 480), texturesWithLogo());
        Rect bar = layout.bar();
        Placement moved = layout.barPlacement(new Rect(bar.x() + 40.0f, bar.y() - 10.0f, bar.width(), bar.height()));
        assertEquals(new Placement(400, 40, 40, 40), moved);
    }

    record TestTexture(int width, int height) implements EarlyLoadingCanvas.Texture {
    }

}
