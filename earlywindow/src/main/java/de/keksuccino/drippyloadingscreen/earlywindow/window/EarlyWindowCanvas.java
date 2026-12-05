package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingCanvas;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingText;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import java.nio.ByteBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBEasyFont;

/**
 * Draws the early loading screen into the early window with OpenGL. Texts use STB Easy Font, the only font that is available this early.
 */
final class EarlyWindowCanvas implements EarlyLoadingCanvas<LoadedTexture> {

    // STB Easy Font needs roughly 270 bytes of vertex data per character
    private static final int TEXT_VERTEX_BUFFER_CAPACITY = EarlyLoadingText.MAX_LOG_MESSAGE_LENGTH * 300;

    private final EarlyWindowCoreRenderer renderer;
    private final float lineHeight = STBEasyFont.stb_easy_font_height("X");
    private final ByteBuffer textVertices = BufferUtils.createByteBuffer(TEXT_VERTEX_BUFFER_CAPACITY);
    private long frameNanos;

    EarlyWindowCanvas(EarlyWindowCoreRenderer renderer) {
        this.renderer = renderer;
    }

    /**
     * Animated textures show the frame of this time.
     */
    void setFrameNanos(long frameNanos) {
        this.frameNanos = frameNanos;
    }

    @Override
    public void fill(float x, float y, float width, float height, int argb) {
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        this.renderer.drawSolidQuad(x, y, width, height, EarlyLoadingColors.red(argb), EarlyLoadingColors.green(argb), EarlyLoadingColors.blue(argb), EarlyLoadingColors.alpha(argb));
    }

    @Override
    public void texture(LoadedTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
        this.renderer.drawTexturedQuad(texture.currentTextureId(this.frameNanos), x, y, width, height, u0, v0, u1, v1);
    }

    @Override
    public float textWidth(String text) {
        return STBEasyFont.stb_easy_font_width(text);
    }

    @Override
    public float lineHeight() {
        return this.lineHeight;
    }

    @Override
    public void text(String text, float x, float y, float scale, int argb) {
        // Texts get sanitized before, so they always fit into the buffer
        if (text.isEmpty() || text.length() > EarlyLoadingText.MAX_LOG_MESSAGE_LENGTH) {
            return;
        }
        this.textVertices.clear();
        int quadCount = STBEasyFont.stb_easy_font_print(0.0f, 0.0f, text, null, this.textVertices);
        this.textVertices.limit(this.textVertices.capacity());
        this.textVertices.position(0);
        this.renderer.drawText(this.textVertices, quadCount, x, y, EarlyLoadingColors.red(argb), EarlyLoadingColors.green(argb), EarlyLoadingColors.blue(argb), EarlyLoadingColors.alpha(argb), scale);
    }

}
