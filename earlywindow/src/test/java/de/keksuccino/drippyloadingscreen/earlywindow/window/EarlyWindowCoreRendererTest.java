package de.keksuccino.drippyloadingscreen.earlywindow.window;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTexture;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EarlyWindowCoreRendererTest {

    private static final GpuTexture WHITE = new NamedTexture();
    private static final GpuTexture LOGO = new NamedTexture();
    private static final GpuTexture FONT = new NamedTexture();

    @Test
    void quadsWithTheSameTextureGetDrawnInOneBatch() {
        try (RecordingRenderer renderer = new RecordingRenderer()) {
            renderer.beginFrame(100.0f, 50.0f, 0xFFEF323D);
            renderer.quad(FONT, 0, 0, 5, 8, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.quad(FONT, 6, 0, 5, 8, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.quad(FONT, 12, 0, 5, 8, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.endFrame();

            assertEquals(List.of(new Batch(FONT, 18)), renderer.batches);
            assertEquals(1, renderer.finishedFrames);
        }
    }

    @Test
    void textureChangesAndFillsStartNewBatchesInDrawOrder() {
        try (RecordingRenderer renderer = new RecordingRenderer()) {
            renderer.beginFrame(100.0f, 50.0f, 0xFFEF323D);
            renderer.fill(0, 0, 100, 50, 0xFF000000);
            renderer.quad(LOGO, 10, 10, 20, 20, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.fill(10, 40, 80, 2, 0xFFFFFFFF);
            renderer.fill(10, 43, 80, 2, 0xFFFFFFFF);
            renderer.endFrame();

            assertEquals(List.of(new Batch(WHITE, 6), new Batch(LOGO, 6), new Batch(WHITE, 12)), renderer.batches);
        }
    }

    @Test
    void verticesHavePositionTextureCoordinateAndRgbaColor() {
        try (RecordingRenderer renderer = new RecordingRenderer()) {
            renderer.beginFrame(100.0f, 50.0f, 0xFFEF323D);
            renderer.quad(LOGO, 10, 20, 30, 40, 0.25f, 0.5f, 0.75f, 1.0f, 0x80112233);
            renderer.endFrame();

            ByteBuffer vertices = renderer.vertices.getFirst();
            assertEquals(6 * EarlyWindowCoreRenderer.VERTEX_SIZE_BYTES, vertices.remaining());
            // The second vertex is the bottom left corner
            int second = EarlyWindowCoreRenderer.VERTEX_SIZE_BYTES;
            assertEquals(10.0f, vertices.getFloat(second));
            assertEquals(60.0f, vertices.getFloat(second + 4));
            assertEquals(0.25f, vertices.getFloat(second + 8));
            assertEquals(1.0f, vertices.getFloat(second + 12));
            assertEquals(0x11, vertices.get(second + 16));
            assertEquals(0x22, vertices.get(second + 17));
            assertEquals(0x33, vertices.get(second + 18));
            assertEquals((byte) 0x80, vertices.get(second + 19));
        }
    }

    @Test
    void newFrameStartsWithEmptyBatchesAndPassesItsGuiSize() {
        try (RecordingRenderer renderer = new RecordingRenderer()) {
            renderer.beginFrame(100.0f, 50.0f, 0xFFEF323D);
            renderer.quad(LOGO, 0, 0, 1, 1, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.beginFrame(0.5f, 427.0f, 0xFF000000);
            renderer.quad(LOGO, 0, 0, 1, 1, 0, 0, 1, 1, 0xFFFFFFFF);
            renderer.endFrame();

            assertEquals(List.of(new Batch(LOGO, 6)), renderer.batches);
            // The GUI size never gets smaller than one pixel
            assertEquals(1.0f, renderer.guiWidth);
            assertEquals(427.0f, renderer.guiHeight);
            assertEquals(0xFF000000, renderer.backgroundColor);
        }
    }

    @Test
    void batchesGrowBeyondTheirInitialCapacity() {
        try (RecordingRenderer renderer = new RecordingRenderer()) {
            renderer.beginFrame(100.0f, 50.0f, 0xFFEF323D);
            for (int i = 0; i < 1000; i++) {
                renderer.quad(FONT, i, 0, 1, 1, 0, 0, 1, 1, 0xFFFFFFFF);
            }
            renderer.endFrame();

            assertEquals(List.of(new Batch(FONT, 6000)), renderer.batches);
            ByteBuffer vertices = renderer.vertices.getFirst();
            assertEquals(999.0f, vertices.getFloat(999 * 6 * EarlyWindowCoreRenderer.VERTEX_SIZE_BYTES));
        }
    }

    private record Batch(GpuTexture texture, int vertexCount) {
    }

    /**
     * Records the batches instead of drawing them.
     */
    private static final class RecordingRenderer extends EarlyWindowCoreRenderer {

        private final List<Batch> batches = new ArrayList<>();
        private final List<ByteBuffer> vertices = new ArrayList<>();
        private float guiWidth;
        private float guiHeight;
        private int backgroundColor;
        private int finishedFrames;

        @Override
        public GpuTexture createTexture(int width, int height, Filter filter) {
            return new NamedTexture();
        }

        @Override
        boolean prepareFrame() {
            return true;
        }

        @Override
        int framebufferWidth() {
            return 1;
        }

        @Override
        int framebufferHeight() {
            return 1;
        }

        @Override
        protected void startFrame(float guiWidth, float guiHeight, int backgroundColor) {
            this.batches.clear();
            this.vertices.clear();
            this.guiWidth = guiWidth;
            this.guiHeight = guiHeight;
            this.backgroundColor = backgroundColor;
        }

        @Override
        protected void finishFrame() {
            this.finishedFrames++;
        }

        @Override
        protected GpuTexture whiteTexture() {
            return WHITE;
        }

        @Override
        protected void drawBatch(GpuTexture texture, ByteBuffer vertices, int vertexCount) {
            this.batches.add(new Batch(texture, vertexCount));
            ByteBuffer copy = ByteBuffer.allocate(vertices.remaining()).order(vertices.order());
            copy.put(vertices.duplicate()).flip();
            this.vertices.add(copy);
        }

    }

    private static final class NamedTexture implements GpuTexture {

        @Override
        public int width() {
            return 1;
        }

        @Override
        public int height() {
            return 1;
        }

        @Override
        public void write(ByteBuffer rgbaPixels) {
        }

        @Override
        public void writeArgb(int[] canvas, int x, int y, int width, int height) {
        }

        @Override
        public ByteBuffer read() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }

    }

}
