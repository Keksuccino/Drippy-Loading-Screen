package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlywindow.window.config.UsageIndicatorOptions;
import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.SystemUsageSampler;
import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.SystemUsageSampler.UsageSnapshot;
import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBEasyFont;

/**
 * Renders the CPU and memory usage indicators of the early window. Every indicator is a bar that fills up with the current usage,
 * plus an optional text centered below the bar.<br>
 * The bar is anchored at the top center of the window and scales with the UI scale, like the other early-window elements.
 * {@code EarlyLoadingEditorScreen} of the main mod mirrors this layout, so keep both in sync.
 */
final class EarlyWindowUsageIndicatorRenderer implements AutoCloseable {

    // Same base text size as the logger overlay
    private static final float TEXT_BASE_SCALE = 1.35f;
    private static final float TEXT_MIN_UI_SCALE = 0.75f;
    private static final float TEXT_SPACING = 3.0f;
    private static final int TEXT_MAX_LENGTH = 128;
    // STB Easy Font needs roughly 270 bytes of vertex data per character
    private static final int TEXT_VERTEX_BUFFER_CAPACITY = TEXT_MAX_LENGTH * 300;
    private static final float FILL_SMOOTHING_SPEED = 6.0f;

    private final SystemUsageSampler sampler = new SystemUsageSampler();
    private final Indicator[] indicators;
    private long lastFrameNanos;

    EarlyWindowUsageIndicatorRenderer(EarlyLoadingOptions options) {
        this.indicators = new Indicator[]{
                new Indicator(UsageIndicatorType.MEMORY, options.memoryIndicator()),
                new Indicator(UsageIndicatorType.CPU, options.cpuIndicator())
        };
    }

    /**
     * Requests the textures of all visible indicators.
     */
    void loadTextures(TextureRequester requester) {
        for (Indicator indicator : this.indicators) {
            if (indicator.options.hidden()) {
                continue;
            }
            String label = indicator.type.optionKey() + " indicator";
            requester.request(indicator.options.backgroundTexturePath(), texture -> indicator.backgroundTexture = texture, label + " background texture");
            requester.request(indicator.options.fillTexturePath(), texture -> indicator.fillTexture = texture, label + " fill texture");
        }
    }

    void render(EarlyWindowCoreRenderer renderer, int windowWidth, int windowHeight, float uiScale, long frameNanos) {
        float deltaSeconds = this.lastFrameNanos == 0L ? 0.0f : Math.max(0.0f, (frameNanos - this.lastFrameNanos) / 1_000_000_000f);
        this.lastFrameNanos = frameNanos;
        UsageSnapshot snapshot = null;
        for (Indicator indicator : this.indicators) {
            if (indicator.options.hidden()) {
                continue;
            }
            if (snapshot == null) {
                snapshot = this.sampler.sample(frameNanos);
            }
            renderIndicator(renderer, indicator, snapshot, windowWidth, uiScale, frameNanos, deltaSeconds);
        }
    }

    private void renderIndicator(EarlyWindowCoreRenderer renderer, Indicator indicator, UsageSnapshot snapshot, int windowWidth, float uiScale, long frameNanos, float deltaSeconds) {
        UsageIndicatorOptions options = indicator.options;
        float width = Math.max(1.0f, options.width() * uiScale);
        float height = Math.max(1.0f, options.height() * uiScale);
        float x = (windowWidth - width) / 2.0f + options.offsetX() * uiScale;
        float y = options.offsetY() * uiScale;

        float targetUsage = Math.max(0.0f, indicator.type.usage(snapshot));
        indicator.displayedUsage += (targetUsage - indicator.displayedUsage) * Math.min(1.0f, deltaSeconds * FILL_SMOOTHING_SPEED);
        float usage = Math.clamp(indicator.displayedUsage, 0.0f, 1.0f);

        // Without a background texture, the bar gets a Vanilla-like frame and the fill sits inside of it
        boolean framed = indicator.backgroundTexture == null;
        if (framed) {
            float border = Math.min(Math.max(1.0f, uiScale), Math.min(width, height) / 2.0f);
            drawFrame(renderer, x, y, width, height, border, options.frameColor());
            float inset = Math.min(border * 2.0f, Math.max(0.0f, (Math.min(width, height) - 1.0f) / 2.0f));
            drawFill(renderer, indicator, x + inset, y + inset, width - inset * 2.0f, height - inset * 2.0f, usage, frameNanos);
        } else {
            renderer.drawTexturedQuad(indicator.backgroundTexture.currentTextureId(frameNanos), x, y, width, height, 0.0f, 0.0f, 1.0f, 1.0f);
            drawFill(renderer, indicator, x, y, width, height, usage, frameNanos);
        }

        renderText(renderer, indicator, snapshot, x + width / 2.0f, y + height + TEXT_SPACING * uiScale, uiScale);
    }

    private void drawFill(EarlyWindowCoreRenderer renderer, Indicator indicator, float x, float y, float width, float height, float usage, long frameNanos) {
        float fillWidth = width * usage;
        if (fillWidth <= 0.0f || height <= 0.0f) {
            return;
        }
        if (indicator.fillTexture != null) {
            renderer.drawTexturedQuad(indicator.fillTexture.currentTextureId(frameNanos), x, y, fillWidth, height, 0.0f, 0.0f, usage, 1.0f);
            return;
        }
        int color = lerpColor(indicator.options.lowUsageColor(), indicator.options.highUsageColor(), usage);
        renderer.drawSolidQuad(x, y, fillWidth, height, red(color), green(color), blue(color), alpha(color));
    }

    private static void drawFrame(EarlyWindowCoreRenderer renderer, float x, float y, float width, float height, float border, int color) {
        float r = red(color);
        float g = green(color);
        float b = blue(color);
        float a = alpha(color);
        float innerWidth = Math.max(0.0f, width - border * 2.0f);
        renderer.drawSolidQuad(x, y, border, height, r, g, b, a);
        renderer.drawSolidQuad(x + width - border, y, border, height, r, g, b, a);
        renderer.drawSolidQuad(x + border, y, innerWidth, border, r, g, b, a);
        renderer.drawSolidQuad(x + border, y + height - border, innerWidth, border, r, g, b, a);
    }

    private void renderText(EarlyWindowCoreRenderer renderer, Indicator indicator, UsageSnapshot snapshot, float centerX, float top, float uiScale) {
        // No text until the first sample is done, so the text doesn't show placeholder values for the first frames
        if (snapshot == UsageSnapshot.UNKNOWN) {
            return;
        }
        // The text only changes when a new sample arrives, so the STB vertex data gets cached between frames
        if (snapshot != indicator.textSnapshot) {
            indicator.textSnapshot = snapshot;
            indicator.updateText(sanitizeText(indicator.type.formatText(indicator.options.text(), snapshot)));
        }
        if (indicator.textQuadCount <= 0) {
            return;
        }
        float textScale = TEXT_BASE_SCALE * Math.max(TEXT_MIN_UI_SCALE, uiScale) * indicator.options.textScale();
        float x = centerX - (indicator.textWidth * textScale) / 2.0f;
        int color = indicator.options.textColor();
        renderer.drawText(indicator.textVertices, indicator.textQuadCount, x, top, red(color), green(color), blue(color), alpha(color), textScale);
    }

    /**
     * STB Easy Font only supports printable ASCII characters, so everything else gets replaced.
     */
    static String sanitizeText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int length = Math.min(text.length(), TEXT_MAX_LENGTH);
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char ch = text.charAt(i);
            builder.append((ch < 32 || ch > 126) ? '?' : ch);
        }
        return builder.toString().strip();
    }

    static int lerpColor(int from, int to, float progress) {
        float t = Math.clamp(progress, 0.0f, 1.0f);
        int a = lerpChannel(from >>> 24, to >>> 24, t);
        int r = lerpChannel((from >> 16) & 0xFF, (to >> 16) & 0xFF, t);
        int g = lerpChannel((from >> 8) & 0xFF, (to >> 8) & 0xFF, t);
        int b = lerpChannel(from & 0xFF, to & 0xFF, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lerpChannel(int from, int to, float progress) {
        return Math.round(from + (to - from) * progress);
    }

    private static float alpha(int color) {
        return ((color >>> 24) & 0xFF) / 255.0f;
    }

    private static float red(int color) {
        return ((color >> 16) & 0xFF) / 255.0f;
    }

    private static float green(int color) {
        return ((color >> 8) & 0xFF) / 255.0f;
    }

    private static float blue(int color) {
        return (color & 0xFF) / 255.0f;
    }

    /**
     * Deletes the textures of the indicators and stops sampling. Needs to get called on the render thread.
     */
    @Override
    public void close() {
        this.sampler.close();
        for (Indicator indicator : this.indicators) {
            if (indicator.backgroundTexture != null) {
                indicator.backgroundTexture.delete();
                indicator.backgroundTexture = null;
            }
            if (indicator.fillTexture != null) {
                indicator.fillTexture.delete();
                indicator.fillTexture = null;
            }
        }
    }

    @FunctionalInterface
    interface TextureRequester {
        void request(String configuredPath, Consumer<LoadedTexture> setter, String label);
    }

    private static final class Indicator {

        private final UsageIndicatorType type;
        private final UsageIndicatorOptions options;
        private LoadedTexture backgroundTexture;
        private LoadedTexture fillTexture;
        private float displayedUsage;
        private UsageSnapshot textSnapshot;
        private ByteBuffer textVertices;
        private int textQuadCount;
        private float textWidth;

        private Indicator(UsageIndicatorType type, UsageIndicatorOptions options) {
            this.type = type;
            this.options = options;
        }

        private void updateText(String text) {
            if (text.isEmpty()) {
                this.textQuadCount = 0;
                this.textWidth = 0.0f;
                return;
            }
            if (this.textVertices == null) {
                this.textVertices = BufferUtils.createByteBuffer(TEXT_VERTEX_BUFFER_CAPACITY);
            }
            this.textVertices.clear();
            this.textQuadCount = STBEasyFont.stb_easy_font_print(0.0f, 0.0f, text, null, this.textVertices);
            this.textVertices.limit(this.textVertices.capacity());
            this.textVertices.position(0);
            this.textWidth = STBEasyFont.stb_easy_font_width(text);
        }

    }

}
