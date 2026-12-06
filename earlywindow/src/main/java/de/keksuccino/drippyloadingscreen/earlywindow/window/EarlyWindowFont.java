package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedImage;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTextureFactory;
import java.nio.ByteBuffer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBEasyFont;

/**
 * The ASCII part of Minecraft's font for the early window, read from Minecraft's {@code ascii.png}. Glyph widths and line height follow
 * Minecraft's {@code BitmapProvider} and its default font definition, so texts look and measure exactly like Minecraft's own texts and like the
 * texts of the editor preview.<br>
 * If Minecraft's font can't be loaded, texts fall back to STB Easy Font, scaled to about the same size.
 */
final class EarlyWindowFont implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    static final String TEXTURE_PATH = "assets/minecraft/textures/font/ascii.png";
    /** Minecraft's {@code Font#lineHeight}. */
    static final int LINE_HEIGHT = 9;
    /** The height of glyphs in GUI pixels, the {@code height} of the ASCII provider of Minecraft's default font. */
    private static final int GLYPH_HEIGHT = 8;
    /** The advance of a space, from the space provider of Minecraft's default font. */
    private static final int SPACE_ADVANCE = 4;
    private static final int GRID_SIZE = 16;
    private static final int FIRST_CHAR = 32;
    private static final int LAST_CHAR = 126;
    private static final float FALLBACK_SCALE = LINE_HEIGHT / 12.0f;
    // STB Easy Font needs roughly 270 bytes of vertex data per character
    private static final int FALLBACK_VERTEX_BYTES_PER_CHAR = 300;

    @Nullable
    private final LoadedTexture texture;
    private final int textureWidth;
    private final int textureHeight;
    private final int cellWidth;
    private final int cellHeight;
    private final int[] advances = new int[LAST_CHAR + 1];
    @Nullable
    private ByteBuffer fallbackVertices;

    private EarlyWindowFont(@Nullable LoadedTexture texture) {
        this.texture = texture;
        this.textureWidth = (texture != null) ? texture.width() : 0;
        this.textureHeight = (texture != null) ? texture.height() : 0;
        this.cellWidth = this.textureWidth / GRID_SIZE;
        this.cellHeight = this.textureHeight / GRID_SIZE;
    }

    /**
     * Loads Minecraft's font from the game jar, or creates the fallback font if that fails. Has to get called on the thread that draws the early window.
     */
    static EarlyWindowFont load(EarlyWindowTextureLoader loader, GpuTextureFactory factory) {
        DecodedImage image = loader.decodeBundled(TEXTURE_PATH);
        if (image == null || image.width() < GRID_SIZE || image.height() < GRID_SIZE) {
            if (image != null) {
                image.close();
            }
            LOGGER.warn("[DRIPPY LOADING SCREEN] Minecraft's font is not available for the early window, so it uses a fallback font");
            return new EarlyWindowFont(null);
        }
        try {
            EarlyWindowFont font = new EarlyWindowFont(loader.upload(image, EarlyWindowTextureLoader.Filter.NEAREST, factory));
            font.measureGlyphs(image);
            return font;
        } finally {
            image.close();
        }
    }

    /**
     * Glyph advances like Minecraft's {@code BitmapProvider}: the width up to the last column with a visible pixel, scaled to the glyph height,
     * plus one pixel of spacing.
     */
    private void measureGlyphs(DecodedImage image) {
        float pixelScale = GLYPH_HEIGHT / (float) this.cellHeight;
        for (int ch = FIRST_CHAR; ch <= LAST_CHAR; ch++) {
            int cellX = (ch % GRID_SIZE) * this.cellWidth;
            int cellY = (ch / GRID_SIZE) * this.cellHeight;
            int actualWidth = 0;
            for (int column = this.cellWidth - 1; column >= 0 && actualWidth == 0; column--) {
                for (int row = 0; row < this.cellHeight; row++) {
                    if (image.alpha(cellX + column, cellY + row) != 0) {
                        actualWidth = column + 1;
                        break;
                    }
                }
            }
            this.advances[ch] = (int) (0.5 + actualWidth * pixelScale) + 1;
        }
        this.advances[' '] = SPACE_ADVANCE;
    }

    private boolean isFallback() {
        return this.texture == null;
    }

    /** The width of the text at a scale of 1, in GUI pixels. Texts must only contain printable ASCII characters. */
    float width(String text) {
        if (isFallback()) {
            return STBEasyFont.stb_easy_font_width(text) * FALLBACK_SCALE;
        }
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += advance(text.charAt(i));
        }
        return width;
    }

    /**
     * Draws a single line of text without shadow, with its top left corner at the given position.
     */
    void draw(EarlyWindowCoreRenderer renderer, String text, float x, float y, float scale, int argb) {
        if (isFallback()) {
            drawFallback(renderer, text, x, y, scale * FALLBACK_SCALE, argb);
            return;
        }
        GpuTexture glyphs = this.texture.currentTexture(0L);
        float glyphWidth = this.cellWidth * (GLYPH_HEIGHT / (float) this.cellHeight) * scale;
        float glyphHeight = GLYPH_HEIGHT * scale;
        float penX = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != ' ' && ch >= FIRST_CHAR && ch <= LAST_CHAR) {
                float u0 = (ch % GRID_SIZE) * this.cellWidth / (float) this.textureWidth;
                float v0 = (ch / GRID_SIZE) * this.cellHeight / (float) this.textureHeight;
                renderer.quad(glyphs, penX, y, glyphWidth, glyphHeight, u0, v0, u0 + this.cellWidth / (float) this.textureWidth, v0 + this.cellHeight / (float) this.textureHeight, argb);
            }
            penX += advance(ch) * scale;
        }
    }

    private int advance(char ch) {
        return (ch >= FIRST_CHAR && ch <= LAST_CHAR) ? this.advances[ch] : this.advances['?'];
    }

    /**
     * STB Easy Font builds its characters from solid quads, which get drawn as fills.
     */
    private void drawFallback(EarlyWindowCoreRenderer renderer, String text, float x, float y, float scale, int argb) {
        int requiredBytes = Math.max(1, text.length()) * FALLBACK_VERTEX_BYTES_PER_CHAR;
        if (this.fallbackVertices == null || this.fallbackVertices.capacity() < requiredBytes) {
            this.fallbackVertices = BufferUtils.createByteBuffer(requiredBytes);
        }
        ByteBuffer vertices = this.fallbackVertices;
        vertices.clear();
        int quadCount = STBEasyFont.stb_easy_font_print(0.0f, 0.0f, text, null, vertices);
        // Every vertex has three floats for its position and four bytes for its color, every quad four vertices
        for (int quad = 0; quad < quadCount; quad++) {
            int first = quad * 4 * 16;
            int third = first + 2 * 16;
            float left = vertices.getFloat(first);
            float top = vertices.getFloat(first + Float.BYTES);
            float right = vertices.getFloat(third);
            float bottom = vertices.getFloat(third + Float.BYTES);
            renderer.fill(x + left * scale, y + top * scale, (right - left) * scale, (bottom - top) * scale, argb);
        }
    }

    /**
     * Takes the font texture off the GPU, see {@link LoadedTexture#moveOffGpu()}. Has to get called on the thread that draws the early window.
     */
    void moveOffGpu() {
        if (this.texture != null) {
            this.texture.moveOffGpu();
        }
    }

    /**
     * Puts the font texture back on the GPU, see {@link LoadedTexture#moveToGpu(GpuTextureFactory)}. Has to get called on the thread that draws the
     * early window.
     */
    void moveToGpu(GpuTextureFactory factory) {
        if (this.texture != null) {
            this.texture.moveToGpu(factory);
        }
    }

    /**
     * Deletes the font texture. Has to get called on the thread that draws the early window.
     */
    @Override
    public void close() {
        if (this.texture != null) {
            this.texture.delete();
        }
    }

}
