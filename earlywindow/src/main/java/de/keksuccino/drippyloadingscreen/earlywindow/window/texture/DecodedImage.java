package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.nio.ByteBuffer;
import org.lwjgl.stb.STBImage;

/**
 * A static image decoded by STB, with 8-bit RGBA pixels in native memory. The pixels only stay readable until {@link #close()} frees them.
 */
public final class DecodedImage implements DecodedTexture {

    private final int width;
    private final int height;
    private ByteBuffer pixels;

    /**
     * @param pixels RGBA pixels allocated by STB, row by row from the top.
     */
    DecodedImage(int width, int height, ByteBuffer pixels) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    /**
     * The RGBA pixels, 4 bytes per pixel, row by row from the top.
     *
     * @throws IllegalStateException If the image got closed already.
     */
    public ByteBuffer pixels() {
        if (this.pixels == null) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] The decoded image got closed already!");
        }
        return this.pixels;
    }

    /**
     * The alpha value (0 to 255) of the pixel at the given position, with 0, 0 at the top left.
     *
     * @throws IllegalStateException If the image got closed already.
     */
    public int alpha(int x, int y) {
        return pixels().get((y * this.width + x) * 4 + 3) & 0xFF;
    }

    @Override
    public void close() {
        if (this.pixels != null) {
            STBImage.stbi_image_free(this.pixels);
            this.pixels = null;
        }
    }

}
