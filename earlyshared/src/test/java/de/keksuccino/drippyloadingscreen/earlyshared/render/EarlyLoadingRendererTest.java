package de.keksuccino.drippyloadingscreen.earlyshared.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayoutTest.TestTexture;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class EarlyLoadingRendererTest {

    private static final Viewport VIEWPORT = new Viewport(854, 480, 854, 480, 854, 480);

    private final EarlyLoadingRenderer<TestTexture> renderer = new EarlyLoadingRenderer<>();
    private final RecordingCanvas canvas = new RecordingCanvas();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();

    @AfterEach
    void closeRenderer() {
        this.renderer.close();
    }

    private EarlyLoadingLayout render(Map<String, String> values, int backgroundColor, List<LoggerMessage> messages, boolean preview) {
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(values);
        return this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(options, VIEWPORT, new EarlyLoadingTextures<>(), backgroundColor, this.progress, messages, preview, 1L));
    }

    @Test
    void fillsTheWholeWindowWithAnOpaqueBackgroundColor() {
        render(Map.of(), 0x00123456, List.of(), false);
        Fill background = this.canvas.fills.get(0);
        assertEquals(new Fill(0.0f, 0.0f, 854.0f, 480.0f, 0xFF123456), background);
    }

    @Test
    void drawsTheVanillaLikeBarWithItsColors() {
        this.progress.update(0.5f, 10.0f);
        EarlyLoadingLayout layout = render(Map.of("early_loading_bar_frame_color", "#112233", "early_loading_bar_fill_color", "#445566"), 0xFFEF323D, List.of(), false);
        Rect bar = layout.bar();
        long frameFills = this.canvas.fills.stream().filter(fill -> fill.argb() == 0xFF112233).count();
        assertEquals(4, frameFills, "the frame has four sides");
        Fill barFill = this.canvas.fills.stream().filter(fill -> fill.argb() == 0xFF445566).findFirst().orElseThrow();
        float inset = layout.pixelScale() * 2.0f;
        assertEquals(bar.x() + inset, barFill.x(), 0.001f);
        assertEquals((bar.width() - inset * 2.0f) * 0.5f, barFill.width(), 0.001f, "the fill sits inside the frame and shows the progress");
    }

    @Test
    void showsTheProgressTextOnlyWhenEnabled() {
        this.progress.update(0.426f, 10.0f);
        EarlyLoadingLayout hidden = render(Map.of(), 0xFF000000, List.of(), false);
        assertTrue(this.canvas.texts.isEmpty());
        assertNull(hidden.barText());

        EarlyLoadingLayout shown = render(Map.of("early_loading_bar_show_text", "true", "early_loading_bar_text_color", "#00FF00"), 0xFF000000, List.of(), false);
        assertEquals(1, this.canvas.texts.size());
        DrawnText text = this.canvas.texts.get(0);
        assertEquals("43%", text.text());
        assertEquals(0xFF00FF00, text.argb());
        Rect textBounds = shown.barText();
        assertNotNull(textBounds);
        assertEquals(shown.bar().x() + shown.bar().width() / 2.0f, textBounds.x() + textBounds.width() / 2.0f, 0.001f, "the text is centered below the bar");
        assertTrue(textBounds.y() > shown.bar().bottom());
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
        render(values, 0xFF000000, messages, false);
        assertEquals(1, this.canvas.fills.size(), "only the background got drawn");
        assertTrue(this.canvas.texts.isEmpty());

        this.canvas.clear();
        EarlyLoadingLayout preview = render(values, 0xFF000000, messages, true);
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
        EarlyLoadingLayout layout = render(Map.of("early_loading_logger_text_color", "#FFAA00"), 0xFF000000, messages, false);
        assertEquals(6, this.canvas.texts.size(), "the logger shows up to six lines");
        assertEquals("Message 5", this.canvas.texts.get(0).text(), "the oldest visible line is at the top");
        assertEquals("Message 0", this.canvas.texts.get(5).text());
        assertTrue(this.canvas.texts.get(5).y() > this.canvas.texts.get(0).y());
        assertEquals(0xFFFFAA00, this.canvas.texts.get(5).argb());
        Rect logger = layout.logger();
        assertNotNull(logger);
        assertEquals(layout.loggerBottom(), logger.bottom(), 0.001f);
    }

    @Test
    void fadesOutOldLoggerLines() {
        List<LoggerMessage> messages = List.of(new LoggerMessage("Fresh", 0), new LoggerMessage("Gone", 60_000));
        render(Map.of(), 0xFF000000, messages, false);
        assertEquals(1, this.canvas.texts.size());
        assertEquals("Fresh", this.canvas.texts.get(0).text());
    }

    @Test
    void drawsBothHalvesOfTheBundledMojangLogo() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setLogo(new TestTexture(512, 512), true);
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(Map.of());
        EarlyLoadingLayout layout = this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(options, VIEWPORT, textures, 0xFF000000, this.progress, List.of(), false, 1L));
        assertEquals(2, this.canvas.textures.size());
        DrawnTexture left = this.canvas.textures.get(0);
        DrawnTexture right = this.canvas.textures.get(1);
        assertEquals(layout.logo().x(), left.x(), 0.001f);
        assertEquals(0.5f, left.v1(), 0.001f, "the left half is the top half of the texture");
        assertEquals(0.5f, right.v0(), 0.001f, "the right half is the bottom half of the texture");
        assertEquals(layout.logo().width(), left.width() + right.width(), 0.001f);
    }

    @Test
    void drawsOnlyTheFilledPartOfTheProgressTexture() {
        EarlyLoadingTextures<TestTexture> textures = new EarlyLoadingTextures<>();
        textures.setBarProgress(new TestTexture(100, 10));
        this.progress.update(0.25f, 10.0f);
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(Map.of());
        EarlyLoadingLayout layout = this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(options, VIEWPORT, textures, 0xFF000000, this.progress, List.of(), false, 1L));
        DrawnTexture fill = this.canvas.textures.get(this.canvas.textures.size() - 1);
        assertEquals(layout.bar().width() * 0.25f, fill.width(), 0.001f);
        assertEquals(0.25f, fill.u1(), 0.001f, "the texture gets cut, not squished");
    }

    @Test
    void runsTheEndlessAnimationWhileTheProgressIsUnknown() {
        EarlyLoadingProgress unknown = new EarlyLoadingProgress();
        unknown.update(-1.0f, 1.0f);
        assertTrue(unknown.isIndeterminate());
        assertEquals(0.4f, unknown.indeterminateOffset(), 0.001f);
        unknown.update(0.5f, 10.0f);
        assertFalse(unknown.isIndeterminate());
        assertEquals(0.5f, unknown.displayedProgress(), 0.001f);
        unknown.complete();
        assertEquals(1.0f, unknown.displayedProgress(), 0.001f);
    }

    record Fill(float x, float y, float width, float height, int argb) {
    }

    record DrawnTexture(float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
    }

    record DrawnText(String text, float x, float y, float scale, int argb) {
    }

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
            return 8.0f;
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            this.texts.add(new DrawnText(text, x, y, scale, argb));
        }

    }

}
