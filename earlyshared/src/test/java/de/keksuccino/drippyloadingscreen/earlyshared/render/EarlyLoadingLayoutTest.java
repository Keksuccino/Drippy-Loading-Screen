package de.keksuccino.drippyloadingscreen.earlyshared.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Placement;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EarlyLoadingLayoutTest {

    /** 1708x960 pixels at GUI scale 4, a 854x480 window on a HiDPI screen. */
    private static final Viewport VIEWPORT = Viewport.ofFramebuffer(1708, 960, 4);

    private static EarlyLoadingLayout layout(Map<String, String> values, Viewport viewport, EarlyLoadingTextures<TestTexture> textures) {
        return new EarlyLoadingLayout(EarlyLoadingOptionsParser.parse(values), viewport, textures);
    }

    private static EarlyLoadingTextures<TestTexture> mojangLogo() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setLogo(new TestTexture(512, 512), true);
        return textures;
    }

    @Test
    void sizesTheViewportInGuiPixelsLikeMinecraft() {
        assertEquals(new Viewport(427, 240, 4), VIEWPORT);
        assertEquals(new Viewport(428, 241, 4), Viewport.ofFramebuffer(1709, 961, 4), "partial GUI pixels round up");
    }

    @Test
    void defaultLogoAndBarMatchMinecraftsLoadingScreen() {
        EarlyLoadingLayout layout = layout(Map.of(), VIEWPORT, mojangLogo());
        assertEquals(new Rect(93, 90, 240, 60), layout.logo());
        assertEquals(new Rect(93, 194, 240, 10), layout.bar());

        // Sizes that don't divide evenly round like Minecraft's int math
        EarlyLoadingLayout odd = layout(Map.of(), new Viewport(641, 361, 2), mojangLogo());
        assertEquals(new Rect(140, 135, 360, 90), odd.logo());
        assertEquals(new Rect(140, 295, 360, 10), odd.bar());
    }

    @Test
    void vanillaGeometryHelpersMatchTheDefaultLayout() {
        EarlyLoadingLayout layout = layout(Map.of(), VIEWPORT, mojangLogo());
        assertEquals(EarlyLoadingLayout.vanillaLogo(427, 240), layout.logo());
        assertEquals(EarlyLoadingLayout.vanillaBar(427, 240), layout.bar());
        assertEquals(199, EarlyLoadingLayout.vanillaBarCenterY(240));
    }

    @Test
    void offsetsMoveElementsAwayFromTheirVanillaSpot() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_logo_position_offset_x", "10");
        values.put("early_loading_logo_position_offset_y", "-20");
        values.put("early_loading_bar_position_offset_y", "7");
        EarlyLoadingLayout layout = layout(values, VIEWPORT, mojangLogo());
        assertEquals(new Rect(103, 70, 240, 60), layout.logo());
        assertEquals(new Rect(93, 201, 240, 10), layout.bar());
    }

    @Test
    void customBarSizeStaysCenteredOnTheVanillaSpot() {
        EarlyLoadingLayout layout = layout(Map.of("early_loading_bar_width", "100", "early_loading_bar_height", "20"), VIEWPORT, mojangLogo());
        assertEquals(new Rect(163, 189, 100, 20), layout.bar());
    }

    @Test
    void customLogoImagesFitIntoTheAreaOfMinecraftsLogo() {
        EarlyLoadingTextures<TestTexture> square = new EarlyLoadingTextures<>();
        square.setLogo(new TestTexture(100, 100), false);
        assertEquals(new Rect(183, 90, 60, 60), layout(Map.of(), VIEWPORT, square).logo());

        EarlyLoadingTextures<TestTexture> wide = new EarlyLoadingTextures<>();
        wide.setLogo(new TestTexture(800, 100), false);
        assertEquals(new Rect(93, 105, 240, 30), layout(Map.of(), VIEWPORT, wide).logo());

        // A configured width keeps the aspect ratio of the image
        assertEquals(new Rect(173, 100, 80, 40), layout(Map.of("early_loading_logo_width", "80"), VIEWPORT, withLogo(new TestTexture(200, 100))).logo());
    }

    @Test
    void anchorsWatermarksAtTheirCorners() {
        EarlyLoadingLayout layout = layout(Map.of("early_loading_bottom_right_watermark_position_offset_x", "-5"), VIEWPORT, new EarlyLoadingTextures<>());
        assertEquals(new Rect(0, 0, 50, 50), layout.watermark(WatermarkCorner.TOP_LEFT));
        assertEquals(new Rect(427 - 50 - 5, 240 - 50, 50, 50), layout.watermark(WatermarkCorner.BOTTOM_RIGHT));
    }

    @Test
    void watermarksWithoutSizeUseTheImageSize() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setWatermark(WatermarkCorner.TOP_RIGHT, new TestTexture(32, 16));
        EarlyLoadingLayout layout = layout(Map.of("early_loading_top_right_watermark_width", "0", "early_loading_top_right_watermark_height", "-1"), VIEWPORT, textures);
        assertEquals(new Rect(427 - 32, 0, 32, 16), layout.watermark(WatermarkCorner.TOP_RIGHT));
    }

    @Test
    void textScalesKeepFontPixelsOnWholePhysicalPixels() {
        EarlyLoadingLayout layout = layout(Map.of(), VIEWPORT, mojangLogo());
        assertEquals(1.0f, layout.textScale(1.0f));
        assertEquals(1.0f, layout.textScale(1.1f), "4.4 physical pixels round to 4");
        assertEquals(1.25f, layout.textScale(1.3f));
        assertEquals(0.25f, layout.textScale(0.01f), "at least one physical pixel");
        assertEquals(10.25f, layout.snap(10.3f));
    }

    @Test
    void placementsTurnElementsBackIntoTheirOptions() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_logo_position_offset_x", "12");
        values.put("early_loading_bar_width", "120");
        values.put("early_loading_bar_height", "8");
        values.put("early_loading_bar_position_offset_x", "-30");
        values.put("early_loading_bar_position_offset_y", "20");
        values.put("early_loading_top_right_watermark_position_offset_x", "-7");
        values.put("early_loading_top_right_watermark_position_offset_y", "9");
        values.put("early_loading_cpu_indicator_position_offset_y", "40");
        values.put("early_loading_logger_position_offset_x", "25");
        values.put("early_loading_logger_position_offset_y", "-15");
        EarlyLoadingLayout layout = layout(values, new Viewport(641, 361, 2), mojangLogo());

        assertEquals(new Placement(360, 90, 12, 0), layout.logoPlacement(layout.logo()));
        assertEquals(new Placement(120, 8, -30, 20), layout.barPlacement(layout.bar()));
        assertEquals(new Placement(50, 50, -7, 9), layout.watermarkPlacement(WatermarkCorner.TOP_RIGHT, layout.watermark(WatermarkCorner.TOP_RIGHT)));
        assertEquals(new Placement(100, 7, 55, 40), layout.usageIndicatorPlacement(layout.usageIndicator(UsageIndicatorType.CPU)));
        Rect logger = new Rect(layout.loggerX(), layout.loggerBottom() - 60, 50, 60);
        assertEquals(new Placement(0, 0, 25, -15), layout.loggerPlacement(logger));
    }

    @Test
    void placementsOfMovedElementsKeepTheirSize() {
        EarlyLoadingLayout layout = layout(Map.of(), VIEWPORT, mojangLogo());
        Rect bar = layout.bar();
        Placement moved = layout.barPlacement(new Rect(bar.x() + 40, bar.y() - 10, bar.width(), bar.height()));
        assertEquals(new Placement(240, 10, 40, -10), moved);
    }

    private static EarlyLoadingTextures<TestTexture> withLogo(TestTexture texture) {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setLogo(texture, false);
        return textures;
    }

    record TestTexture(int width, int height) implements EarlyLoadingCanvas.Texture {
    }

}
