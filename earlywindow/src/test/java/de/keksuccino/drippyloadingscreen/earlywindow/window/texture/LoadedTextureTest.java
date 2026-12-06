package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.BLEND_OP_SOURCE;
import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.DISPOSE_OP_NONE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.FakeGpuTextures.FakeTexture;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Textures move from the OpenGL context of the early window to the render backend Minecraft hands over, when NeoForge hands the early window over.
 */
class LoadedTextureTest {

    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    private static final int HALF_BLUE = 0x800000FF;
    private static final long DURATION = 100_000_000L;
    private static final long START = 5_000_000_000L;

    private static DecodedAnimation.Frame fullFrame(int width, int height, int color) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, color);
        return new DecodedAnimation.Frame(pixels, width, 0, 0, width, height, DISPOSE_OP_NONE, BLEND_OP_SOURCE, DURATION);
    }

    private static int[] filled(int size, int color) {
        int[] pixels = new int[size];
        Arrays.fill(pixels, color);
        return pixels;
    }

    @Test
    void staticTextureKeepsItsPixelsAndFilterWhenItMovesToAnotherGpu() {
        FakeGpuTextures glTextures = new FakeGpuTextures(true);
        FakeTexture original = glTextures.createTexture(2, 1, Filter.LINEAR);
        original.pixels[0] = RED;
        original.pixels[1] = HALF_BLUE;
        LoadedTexture texture = new LoadedTexture(original, Filter.LINEAR, null, null);

        texture.moveOffGpu();
        assertTrue(original.closed);
        FakeGpuTextures backendTextures = new FakeGpuTextures(false);
        texture.moveToGpu(backendTextures);

        assertEquals(1, backendTextures.created.size());
        FakeTexture moved = backendTextures.created.getFirst();
        assertSame(moved, texture.currentTexture(START));
        assertEquals(Filter.LINEAR, moved.filter);
        assertArrayEquals(new int[]{RED, HALF_BLUE}, moved.pixels);
    }

    @Test
    void animationKeepsPlayingWhereItWasWithoutGettingReadBack() {
        DecodedAnimation animation = new DecodedAnimation(2, 2, new DecodedAnimation.Frame[]{fullFrame(2, 2, RED), fullFrame(2, 2, GREEN), fullFrame(2, 2, BLUE)}, 0);
        // These textures throw when they get read back, so the test fails if the animation reads its pixels back instead of using its canvas
        FakeGpuTextures glTextures = new FakeGpuTextures(false);
        LoadedTexture texture = new EarlyWindowTextureLoader(null, null).upload(animation, Filter.NEAREST, glTextures);
        texture.currentTexture(START);
        texture.currentTexture(START + DURATION);
        assertArrayEquals(filled(4, GREEN), glTextures.created.getFirst().pixels);

        texture.moveOffGpu();
        FakeGpuTextures backendTextures = new FakeGpuTextures(false);
        texture.moveToGpu(backendTextures);

        FakeTexture moved = backendTextures.created.getFirst();
        assertEquals(Filter.NEAREST, moved.filter);
        assertArrayEquals(filled(4, GREEN), moved.pixels);
        assertSame(moved, texture.currentTexture(START + 2 * DURATION));
        assertArrayEquals(filled(4, BLUE), moved.pixels);
    }

    @Test
    void textureWhosePixelsCantGetReadBackBecomesTransparent() {
        FakeGpuTextures glTextures = new FakeGpuTextures(true);
        FakeTexture original = glTextures.createTexture(2, 1, Filter.NEAREST);
        Arrays.fill(original.pixels, RED);
        original.failReading = true;
        LoadedTexture texture = new LoadedTexture(original, Filter.NEAREST, null, null);

        assertThrows(IllegalStateException.class, texture::moveOffGpu);
        assertTrue(original.closed);
        FakeGpuTextures backendTextures = new FakeGpuTextures(false);
        texture.moveToGpu(backendTextures);

        assertArrayEquals(new int[]{0, 0}, backendTextures.created.getFirst().pixels);
    }

    @Test
    void textureOffTheGpuCantGetDrawn() {
        FakeGpuTextures glTextures = new FakeGpuTextures(true);
        LoadedTexture texture = new LoadedTexture(glTextures.createTexture(1, 1, Filter.NEAREST), Filter.NEAREST, null, null);

        texture.moveOffGpu();

        assertThrows(IllegalStateException.class, () -> texture.currentTexture(START));
        texture.delete();
    }

    @Test
    void textureOnTheGpuStaysWhereItIs() {
        FakeGpuTextures glTextures = new FakeGpuTextures(true);
        FakeTexture original = glTextures.createTexture(1, 1, Filter.NEAREST);
        LoadedTexture texture = new LoadedTexture(original, Filter.NEAREST, null, null);
        FakeGpuTextures backendTextures = new FakeGpuTextures(false);

        texture.moveToGpu(backendTextures);

        assertTrue(backendTextures.created.isEmpty());
        assertSame(original, texture.currentTexture(START));
    }

}
