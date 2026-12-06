package de.keksuccino.drippyloadingscreen.earlyshared.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayoutTest.TestTexture;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EarlyLoadingRendererTest {

    private static final Viewport VIEWPORT = Viewport.ofFramebuffer(1708, 960, 4);
    private static final int FRAME_COLOR = 0xFF112233;
    private static final int FILL_COLOR = 0xFF445566;

    private final EarlyLoadingRenderer<TestTexture> renderer = new EarlyLoadingRenderer<>();
    private final RecordingCanvas canvas = new RecordingCanvas();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();

    @AfterEach
    void closeRenderer() {
        this.renderer.close();
    }

    private EarlyLoadingLayout render(Map<String, String> values, EarlyLoadingTextures<TestTexture> textures, StartupStatus status, List<LoggerMessage> messages, boolean preview) {
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(values);
        return this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(options, VIEWPORT, textures, 0x00123456, this.progress, status, messages, preview, 1L));
    }

    private EarlyLoadingLayout render(Map<String, String> values) {
        return render(values, new EarlyLoadingTextures<>(), StartupStatus.UNKNOWN, List.of(), false);
    }

    private static Map<String, String> barColors() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_bar_frame_color", "#112233");
        values.put("early_loading_bar_fill_color", "#445566");
        return values;
    }

    /** Jumps the smoothed progress straight to the value. */
    private void setProgress(float value) {
        this.progress.update(value, 100.0f);
    }

    @Test
    void fillsTheWholeWindowWithAnOpaqueBackgroundColor() {
        render(Map.of());
        assertEquals(new Fill(0, 0, 427, 240, 0xFF123456), this.canvas.fills.get(0));
    }

    @Test
    void drawsTheProgressBarExactlyLikeMinecraftsLoadingScreen() {
        setProgress(0.5f);
        render(barColors());
        // LoadingOverlay#extractProgressBar for a bar from (93, 194) to (333, 204): fill first, then the four frame lines
        List<Fill> bar = this.canvas.fills.subList(1, 6);
        assertEquals(List.of(
                new Fill(95, 196, 117, 6, FILL_COLOR),
                new Fill(94, 194, 238, 1, FRAME_COLOR),
                new Fill(94, 203, 238, 1, FRAME_COLOR),
                new Fill(93, 194, 1, 10, FRAME_COLOR),
                new Fill(332, 194, 1, 10, FRAME_COLOR)
        ), bar);
    }

    @Test
    void fillsTheBarInWholeGuiPixels() {
        // Minecraft's fill swaps reversed corners, so at the very start the fill covers the gap left of it, like in Minecraft
        render(barColors());
        assertEquals(new Fill(93, 196, 2, 6, FILL_COLOR), this.canvas.fills.get(1));
        this.canvas.clear();
        setProgress(0.001f);
        render(barColors());
        assertEquals(new Fill(94, 196, 1, 6, FILL_COLOR), this.canvas.fills.get(1), "the fill gets rounded up to whole pixels");
        this.canvas.clear();
        this.progress.complete();
        render(barColors());
        assertEquals(new Fill(95, 196, 236, 6, FILL_COLOR), this.canvas.fills.get(1), "a full bar leaves the same gap on both sides");
    }

    @Test
    void smoothsTheProgressLikeMinecraft() {
        this.progress.update(1.0f, 1.0f / 60.0f);
        assertEquals(0.05f, this.progress.displayedProgress(), 0.0001f, "one frame at 60 FPS moves 5% of the way");
        EarlyLoadingProgress halfFrames = new EarlyLoadingProgress();
        halfFrames.update(1.0f, 1.0f / 120.0f);
        halfFrames.update(1.0f, 1.0f / 120.0f);
        assertEquals(0.05f, halfFrames.displayedProgress(), 0.0001f, "the speed doesn't depend on the frame rate");
    }

    @Test
    void showsTheProgressTextWithItsPlaceholdersOnlyWhenEnabled() {
        setProgress(0.426f);
        EarlyLoadingLayout hidden = render(Map.of());
        assertTrue(this.canvas.texts.isEmpty());
        assertNull(hidden.barText());

        Map<String, String> values = new HashMap<>();
        values.put("early_loading_bar_show_text", "true");
        values.put("early_loading_bar_text", "{progress}% {phase} {step}/{steps} {eta}");
        values.put("early_loading_bar_text_color", "#00FF00");
        EarlyLoadingLayout shown = render(values, new EarlyLoadingTextures<>(), new StartupStatus(0.5f, "Common setup", 3, 42, 75), List.of(), false);
        assertEquals(1, this.canvas.texts.size());
        DrawnText text = this.canvas.texts.get(0);
        assertEquals("43% Common setup 3/42 1m 15s", text.text());
        assertEquals(0xFF00FF00, text.argb());
        Rect textBounds = shown.barText();
        assertNotNull(textBounds);
        assertEquals(shown.bar().centerX(), textBounds.centerX(), 0.25f, "the text is centered below the bar");
        assertEquals(shown.bar().bottom() + 2, textBounds.y());
    }

    @Test
    void skipsHiddenElementsOutsideOfThePreview() {
        Map<String, String> values = new HashMap<>();
        values.put("early_loading_hide_bar", "true");
        values.put("early_loading_hide_logger", "true");
        // The preview also shows the hidden usage indicators, so their texts must not get in the way of the text count
        values.put("early_loading_cpu_indicator_text", "");
        values.put("early_loading_memory_indicator_text", "");
        List<LoggerMessage> messages = List.of(new LoggerMessage("Loading", 0));
        render(values, new EarlyLoadingTextures<>(), StartupStatus.UNKNOWN, messages, false);
        assertEquals(1, this.canvas.fills.size(), "only the background got drawn");
        assertTrue(this.canvas.texts.isEmpty());

        this.canvas.clear();
        EarlyLoadingLayout preview = render(values, new EarlyLoadingTextures<>(), StartupStatus.UNKNOWN, messages, true);
        assertTrue(this.canvas.fills.size() > 1, "the preview still shows hidden elements");
        assertEquals(1, this.canvas.texts.size());
        assertNotNull(preview.logger());
    }

    @Test
    void stacksLoggerLinesWithTheNewestAtTheBottom() {
        List<LoggerMessage> messages = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            messages.add(new LoggerMessage("Message " + i, 0));
        }
        EarlyLoadingLayout layout = render(Map.of("early_loading_logger_text_color", "#FFAA00"), new EarlyLoadingTextures<>(), StartupStatus.UNKNOWN, messages, false);
        assertEquals(6, this.canvas.texts.size(), "the logger shows up to six lines");
        assertEquals("Message 5", this.canvas.texts.get(0).text(), "the oldest visible line is at the top");
        assertEquals("Message 0", this.canvas.texts.get(5).text());
        assertEquals(0.5f, this.canvas.texts.get(5).scale(), "the logger text is half as big as Minecraft's texts by default");
        assertEquals(5.0f, this.canvas.texts.get(5).y() - this.canvas.texts.get(4).y(), "lines are Minecraft's line height plus one pixel apart");
        assertEquals(240 - 4 - 5.0f, this.canvas.texts.get(5).y());
        assertEquals(0xFFFFAA00, this.canvas.texts.get(5).argb());
        Rect logger = layout.logger();
        assertNotNull(logger);
        assertEquals(240 - 4.0f, logger.bottom());
    }

    @Test
    void fadesOutOldLoggerLines() {
        List<LoggerMessage> messages = List.of(new LoggerMessage("Fresh", 0), new LoggerMessage("Gone", 60_000));
        render(Map.of(), new EarlyLoadingTextures<>(), StartupStatus.UNKNOWN, messages, false);
        assertEquals(1, this.canvas.texts.size());
        assertEquals("Fresh", this.canvas.texts.get(0).text());
    }

    @Test
    void drawsBothHalvesOfTheBundledMojangLogo() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setLogo(new TestTexture(512, 512), true);
        EarlyLoadingLayout layout = render(Map.of(), textures, StartupStatus.UNKNOWN, List.of(), false);
        assertEquals(2, this.canvas.textures.size());
        DrawnTexture left = this.canvas.textures.get(0);
        DrawnTexture right = this.canvas.textures.get(1);
        assertEquals(new Rect(93, 90, 120, 60), new Rect(left.x(), left.y(), left.width(), left.height()));
        assertEquals(new Rect(213, 90, 120, 60), new Rect(right.x(), right.y(), right.width(), right.height()));
        assertEquals(0.5f, left.v1(), "the left half is the top half of the texture");
        assertEquals(0.5f, right.v0(), "the right half is the bottom half of the texture");
        assertEquals(layout.logo().width(), left.width() + right.width());
    }

    @Test
    void cutsTheProgressTextureInsteadOfSquishingIt() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setBarProgress(new TestTexture(100, 10));
        setProgress(0.25f);
        render(Map.of(), textures, StartupStatus.UNKNOWN, List.of(), false);
        DrawnTexture fill = this.canvas.textures.get(this.canvas.textures.size() - 1);
        // Without a background image, the fill sits inside the frame of Minecraft's bar
        assertEquals(new DrawnTexture(95, 196, 58, 6, 0.0f, 0.0f, 58 / 236.0f, 1.0f), fill);
    }

    @Test
    void stretchesTheFillOverTheWholeBackgroundImage() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setBarBackground(new TestTexture(100, 10));
        textures.setBarProgress(new TestTexture(100, 10));
        setProgress(0.5f);
        render(Map.of(), textures, StartupStatus.UNKNOWN, List.of(), false);
        assertEquals(new DrawnTexture(93, 194, 240, 10, 0.0f, 0.0f, 1.0f, 1.0f), this.canvas.textures.get(0));
        assertEquals(new DrawnTexture(93, 194, 120, 10, 0.0f, 0.0f, 0.5f, 1.0f), this.canvas.textures.get(1));
    }

    record Fill(float x, float y, float width, float height, int argb) {
    }

    record DrawnTexture(float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
    }

    record DrawnText(String text, float x, float y, float scale, int argb) {
    }

    /**
     * Records what gets drawn. Measures texts like Minecraft's font would measure them if every character was 6 pixels wide.
     */
    static final class RecordingCanvas implements EarlyLoadingCanvas<TestTexture> {

        final List<Fill> fills = new ArrayList<>();
        final List<DrawnTexture> textures = new ArrayList<>();
        final List<DrawnText> texts = new ArrayList<>();

        void clear() {
            this.fills.clear();
            this.textures.clear();
            this.texts.clear();
        }

        @Override
        public void fill(float x, float y, float width, float height, int argb) {
            this.fills.add(new Fill(x, y, width, height, argb));
        }

        @Override
        public void texture(TestTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
            this.textures.add(new DrawnTexture(x, y, width, height, u0, v0, u1, v1));
        }

        @Override
        public float textWidth(String text) {
            return text.length() * 6.0f;
        }

        @Override
        public float lineHeight() {
            return 9.0f;
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            this.texts.add(new DrawnText(text, x, y, scale, argb));
        }

    }

}
