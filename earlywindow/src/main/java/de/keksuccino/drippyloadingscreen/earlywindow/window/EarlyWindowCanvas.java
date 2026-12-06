package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingCanvas;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;

/**
 * Draws the early loading screen in GUI pixels through a {@link EarlyWindowCoreRenderer}: into the early window until NeoForge hands it over to
 * Minecraft, onto Minecraft's window afterward.
 */
final class EarlyWindowCanvas implements EarlyLoadingCanvas<LoadedTexture> {

    private final EarlyWindowCoreRenderer renderer;
    private final EarlyWindowFont font;
    private long frameNanos;

    EarlyWindowCanvas(EarlyWindowCoreRenderer renderer, EarlyWindowFont font) {
        this.renderer = renderer;
        this.font = font;
    }

    /**
     * Animated textures show the frame of this time.
     */
    void setFrameNanos(long frameNanos) {
        this.frameNanos = frameNanos;
    }

    @Override
    public void fill(float x, float y, float width, float height, int argb) {
        if (width > 0.0f && height > 0.0f) {
            this.renderer.fill(x, y, width, height, argb);
        }
    }

    @Override
    public void texture(LoadedTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
        if (width > 0.0f && height > 0.0f) {
            this.renderer.quad(texture.currentTexture(this.frameNanos), x, y, width, height, u0, v0, u1, v1, 0xFFFFFFFF);
        }
    }

    @Override
    public float textWidth(String text) {
        return this.font.width(text);
    }

    @Override
    public float lineHeight() {
        return EarlyWindowFont.LINE_HEIGHT;
    }

    @Override
    public void text(String text, float x, float y, float scale, int argb) {
        if (!text.isEmpty()) {
            this.font.draw(this.renderer, text, x, y, scale, argb);
        }
    }

}
