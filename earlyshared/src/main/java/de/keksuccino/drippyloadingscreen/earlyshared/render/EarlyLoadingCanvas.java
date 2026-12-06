package de.keksuccino.drippyloadingscreen.earlyshared.render;

import org.jetbrains.annotations.NotNull;

/**
 * What {@link EarlyLoadingRenderer} draws on. The early window draws with OpenGL and the editor preview with Minecraft's GUI rendering,
 * so both implement this. All positions and sizes are in GUI pixels. Texts use the ASCII part of Minecraft's font in both.
 *
 * @param <T> The texture type of the canvas.
 */
public interface EarlyLoadingCanvas<T extends EarlyLoadingCanvas.Texture> {

    /** Fills a rectangle with an ARGB color. */
    void fill(float x, float y, float width, float height, int argb);

    /** Draws the given area of the texture, in UV coordinates from 0 to 1, into the rectangle. UVs outside 0 to 1 are allowed. */
    void texture(@NotNull T texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1);

    /** The width of the text at a scale of 1, the same as Minecraft's {@code Font#width}. */
    float textWidth(@NotNull String text);

    /** The height of a line of text at a scale of 1, the same as Minecraft's {@code Font#lineHeight}. */
    float lineHeight();

    /** Draws a single line of text without shadow, with its top left corner at the given position. */
    void text(@NotNull String text, float x, float y, float scale, int argb);

    /**
     * A texture of a canvas.
     */
    interface Texture {

        /** Width of the texture in pixels. */
        int width();

        /** Height of the texture in pixels. */
        int height();

    }

}
