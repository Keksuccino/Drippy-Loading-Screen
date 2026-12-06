package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.system.MemoryUtil;

/**
 * A {@link GpuTextureFactory} whose textures keep their pixels in memory, so tests can check what got uploaded without a GPU.
 */
final class FakeGpuTextures implements GpuTextureFactory {

    final List<FakeTexture> created = new ArrayList<>();
    private final boolean readable;

    /**
     * @param readable If the textures can get read back, like the textures of the early window's own OpenGL context.
     */
    FakeGpuTextures(boolean readable) {
        this.readable = readable;
    }

    @Override
    public FakeTexture createTexture(int width, int height, Filter filter) {
        FakeTexture texture = new FakeTexture(width, height, filter, this.readable);
        this.created.add(texture);
        return texture;
    }

    static final class FakeTexture implements GpuTexture {

        final Filter filter;
        /** ARGB pixels, row by row from the top, like the canvas of an animation. */
        final int[] pixels;
        final List<int[]> argbWrites = new ArrayList<>();
        private final int width;
        private final int height;
        private final boolean readable;
        boolean closed;
        boolean failReading;

        private FakeTexture(int width, int height, Filter filter, boolean readable) {
            this.width = width;
            this.height = height;
            this.filter = filter;
            this.readable = readable;
            this.pixels = new int[width * height];
        }

        @Override
        public int width() {
            return this.width;
        }

        @Override
        public int height() {
            return this.height;
        }

        @Override
        public void write(ByteBuffer rgbaPixels) {
            for (int i = 0; i < this.pixels.length; i++) {
                int offset = rgbaPixels.position() + i * 4;
                int red = rgbaPixels.get(offset) & 0xFF;
                int green = rgbaPixels.get(offset + 1) & 0xFF;
                int blue = rgbaPixels.get(offset + 2) & 0xFF;
                int alpha = rgbaPixels.get(offset + 3) & 0xFF;
                this.pixels[i] = (alpha << 24) | (red << 16) | (green << 8) | blue;
            }
        }

        @Override
        public void writeArgb(int[] canvas, int x, int y, int width, int height) {
            this.argbWrites.add(new int[]{x, y, width, height});
            for (int row = y; row < y + height; row++) {
                System.arraycopy(canvas, row * this.width + x, this.pixels, row * this.width + x, width);
            }
        }

        @Override
        public ByteBuffer read() {
            if (!this.readable) {
                throw new UnsupportedOperationException("Fake texture can't get read back");
            }
            if (this.failReading) {
                throw new IllegalStateException("Fake read-back failure");
            }
            ByteBuffer rgba = MemoryUtil.memAlloc(this.pixels.length * 4);
            for (int i = 0; i < this.pixels.length; i++) {
                int argb = this.pixels[i];
                rgba.put(i * 4, (byte) (argb >> 16)).put(i * 4 + 1, (byte) (argb >> 8)).put(i * 4 + 2, (byte) argb).put(i * 4 + 3, (byte) (argb >>> 24));
            }
            return rgba;
        }

        @Override
        public void close() {
            this.closed = true;
        }

    }

}
