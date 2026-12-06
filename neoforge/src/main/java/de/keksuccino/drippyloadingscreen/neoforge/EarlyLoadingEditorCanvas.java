package de.keksuccino.drippyloadingscreen.neoforge;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingCanvas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the early loading screen preview of {@link EarlyLoadingEditorScreen} with Minecraft's GUI rendering. The early window lays everything out
 * in GUI pixels and uses Minecraft's font, so the preview draws in GUI units with Minecraft's font and looks exactly like the early window.
 */
final class EarlyLoadingEditorCanvas implements EarlyLoadingCanvas<EarlyLoadingEditorCanvas.EditorTexture> {

    private final Font font;
    private GuiGraphics graphics;

    EarlyLoadingEditorCanvas(@NotNull Font font) {
        this.font = font;
    }

    /**
     * Sets the graphics of the current frame. Needs to get called before drawing.
     */
    void setGraphics(@NotNull GuiGraphics graphics) {
        this.graphics = graphics;
    }

    @Override
    public void fill(float x, float y, float width, float height, int argb) {
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        int left = Math.round(x);
        int top = Math.round(y);
        // Other GUI rendering can leave blending disabled
        RenderSystem.enableBlend();
        this.graphics.fill(left, top, Math.max(left + 1, Math.round(x + width)), Math.max(top + 1, Math.round(y + height)), argb);
    }

    /**
     * The GUI of this Minecraft version has no blit with free UV coordinates, so the UVs get turned into an area of texture pixels.
     */
    @Override
    public void texture(@NotNull EditorTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1) {
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        int left = Math.round(x);
        int top = Math.round(y);
        int drawWidth = Math.max(1, Math.round(x + width) - left);
        int drawHeight = Math.max(1, Math.round(y + height) - top);
        int regionWidth = Math.max(1, Math.round((u1 - u0) * texture.width()));
        int regionHeight = Math.max(1, Math.round((v1 - v0) * texture.height()));
        RenderSystem.enableBlend();
        this.graphics.blit(texture.location(), left, top, drawWidth, drawHeight, u0 * texture.width(), v0 * texture.height(), regionWidth, regionHeight, texture.width(), texture.height());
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
        this.graphics.pose().pushPose();
        this.graphics.pose().translate(x, y, 0.0f);
        this.graphics.pose().scale(scale, scale, 1.0f);
        RenderSystem.enableBlend();
        this.graphics.drawString(this.font, text, 0, 0, argb, false);
        this.graphics.pose().popPose();
    }

    /**
     * A texture of Minecraft's texture manager.
     */
    record EditorTexture(@NotNull ResourceLocation location, int width, int height) implements EarlyLoadingCanvas.Texture {
    }

}
