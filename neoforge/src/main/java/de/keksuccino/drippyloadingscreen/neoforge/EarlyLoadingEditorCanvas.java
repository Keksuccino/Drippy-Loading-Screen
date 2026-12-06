package de.keksuccino.drippyloadingscreen.neoforge;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingCanvas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the early loading screen preview of {@link EarlyLoadingEditorScreen} with Minecraft's GUI rendering. The early window lays everything out
 * in GUI pixels and uses Minecraft's font, so the preview draws in GUI units with Minecraft's font and looks exactly like the early window.
 */
final class EarlyLoadingEditorCanvas implements EarlyLoadingCanvas<EarlyLoadingEditorCanvas.EditorTexture> {

    private final Font font;
    private GuiGraphicsExtractor graphics;

    EarlyLoadingEditorCanvas(@NotNull Font font) {
        this.font = font;
    }

    /**
     * Sets the graphics of the current frame. Needs to get called before drawing.
     */
    void setGraphics(@NotNull GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
    }

    @Override
    public void fill(float x, float y, float width, float height, int argb) {
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        int left = Math.round(x);
        int top = Math.round(y);
        this.graphics.fill(left, top, Math.max(left + 1, Math.round(x + width)), Math.max(top + 1, Math.round(y + height)), argb);
    }

    @Override
    public void texture(@NotNull EditorTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        int left = Math.round(x);
        int top = Math.round(y);
        this.graphics.blit(texture.location(), left, top, Math.max(left + 1, Math.round(x + width)), Math.max(top + 1, Math.round(y + height)), u0, u1, v0, v1);
    }

    @Override
    public float textWidth(@NotNull String text) {
        return this.font.width(text);
    }

    @Override
    public float lineHeight() {
        return this.font.lineHeight;
    }

    @Override
    public void text(@NotNull String text, float x, float y, float scale, int argb) {
        this.graphics.pose().pushMatrix();
        this.graphics.pose().translate(x, y);
        this.graphics.pose().scale(scale, scale);
        this.graphics.text(this.font, text, 0, 0, argb, false);
        this.graphics.pose().popMatrix();
    }

    /**
     * A texture of Minecraft's texture manager.
     */
    record EditorTexture(@NotNull Identifier location, int width, int height) implements EarlyLoadingCanvas.Texture {
    }

}
