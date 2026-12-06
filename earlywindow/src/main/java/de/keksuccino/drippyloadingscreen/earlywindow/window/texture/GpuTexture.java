package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.nio.ByteBuffer;

/**
 * A texture of the early window on the GPU, created by a {@link GpuTextureFactory}. Has to get used on the thread that draws the early window.
 */
public interface GpuTexture extends AutoCloseable {

    /** Width in pixels. */
    int width();

    /** Height in pixels. */
    int height();

    /**
     * Replaces all pixels of the texture.
     *
     * @param rgbaPixels RGBA pixels, 4 bytes per pixel, row by row from the top, starting at the position of the buffer.
     */
    void write(ByteBuffer rgbaPixels);

    /**
     * Replaces a region of the texture with the same region of an ARGB canvas that has the size of the texture.
     *
     * @param canvas ARGB pixels, row by row from the top.
     */
    void writeArgb(int[] canvas, int x, int y, int width, int height);

    /**
     * Reads all pixels back, so the texture can get created again in another graphics context. Only textures of the early window's own OpenGL
     * context can do that, because the render backend Minecraft hands over has no read-back.
     *
     * @return RGBA pixels, 4 bytes per pixel, row by row from the top. The caller has to free them with {@code MemoryUtil#memFree}.
     * @throws UnsupportedOperationException If the texture can't get read back.
     */
    ByteBuffer read();

    /**
     * Deletes the texture.
     */
    @Override
    void close();

}
