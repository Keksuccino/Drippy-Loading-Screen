package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTextureFactory;
import java.nio.ByteBuffer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws textured and colored quads in GUI pixels for the early window, batched into as few draw calls as possible: quads only get flushed when the
 * texture changes or the frame ends. Solid fills use a white texture, so they batch with everything else.<br>
 * Until NeoForge hands the early window over to Minecraft, {@link EarlyWindowGlRenderer} draws with the OpenGL context of the early window. Afterward,
 * {@link EarlyWindowBackendRenderer} draws on Minecraft's window with the render backend Minecraft hands over. Both create the textures they draw.<br><br>
 *
 * A frame is {@link #prepareFrame()}, {@link #beginFrame(float, float, int)}, the quads, then {@link #endFrame()}, which shows the frame.
 * Everything has to get called on the thread that draws the early window.
 */
abstract class EarlyWindowCoreRenderer implements GpuTextureFactory, AutoCloseable {

    /** Position and texture coordinate as floats, color as four normalized bytes. */
    static final int VERTEX_SIZE_BYTES = 4 * Float.BYTES + 4;
    /** Quads get drawn as two triangles. */
    static final int VERTICES_PER_QUAD = 6;
    private static final int INITIAL_QUAD_CAPACITY = 256;

    private ByteBuffer vertices = MemoryUtil.memAlloc(INITIAL_QUAD_CAPACITY * VERTICES_PER_QUAD * VERTEX_SIZE_BYTES);
    private int quadCount;
    @Nullable
    private GpuTexture batchTexture;

    /**
     * Gets ready for the next frame.
     *
     * @return {@code false} if no frame can get drawn right now, so the frame has to get skipped.
     */
    abstract boolean prepareFrame();

    /** The width of the frame in pixels, known after {@link #prepareFrame()}. */
    abstract int framebufferWidth();

    /** The height of the frame in pixels, known after {@link #prepareFrame()}. */
    abstract int framebufferHeight();

    /**
     * Starts drawing a frame on the background color.
     *
     * @param guiWidth The width of the framebuffer in GUI pixels, as float like Minecraft's GUI projection.
     * @param backgroundColor The ARGB color behind everything.
     */
    final void beginFrame(float guiWidth, float guiHeight, int backgroundColor) {
        this.vertices.clear();
        this.quadCount = 0;
        this.batchTexture = null;
        startFrame(Math.max(1.0f, guiWidth), Math.max(1.0f, guiHeight), backgroundColor);
    }

    /**
     * Draws everything that is still batched and shows the frame.
     */
    final void endFrame() {
        flush();
        finishFrame();
    }

    /** Sets up drawing a frame, see {@link #beginFrame(float, float, int)}. */
    protected abstract void startFrame(float guiWidth, float guiHeight, int backgroundColor);

    /** Shows the frame, after the last batch got drawn. */
    protected abstract void finishFrame();

    /** The 1x1 white texture solid fills get drawn with. */
    protected abstract GpuTexture whiteTexture();

    /**
     * Draws a batch of quads that all use the same texture.
     *
     * @param vertices The vertices of the batch, from the position to the limit of the buffer. Only valid during the call.
     */
    protected abstract void drawBatch(GpuTexture texture, ByteBuffer vertices, int vertexCount);

    final void fill(float x, float y, float width, float height, int argb) {
        quad(whiteTexture(), x, y, width, height, 0.0f, 0.0f, 1.0f, 1.0f, argb);
    }

    final void quad(GpuTexture texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1, int argb) {
        if (texture != this.batchTexture) {
            flush();
            this.batchTexture = texture;
        }
        ensureCapacity(this.quadCount + 1);
        float x1 = x + width;
        float y1 = y + height;
        putVertex(x, y, u0, v0, argb);
        putVertex(x, y1, u0, v1, argb);
        putVertex(x1, y1, u1, v1, argb);
        putVertex(x1, y1, u1, v1, argb);
        putVertex(x1, y, u1, v0, argb);
        putVertex(x, y, u0, v0, argb);
        this.quadCount++;
    }

    private void putVertex(float x, float y, float u, float v, int argb) {
        this.vertices.putFloat(x).putFloat(y).putFloat(u).putFloat(v)
                .put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
    }

    private void flush() {
        if (this.quadCount == 0 || this.batchTexture == null) {
            return;
        }
        this.vertices.flip();
        drawBatch(this.batchTexture, this.vertices, this.quadCount * VERTICES_PER_QUAD);
        this.vertices.clear();
        this.quadCount = 0;
    }

    private void ensureCapacity(int quads) {
        int requiredBytes = quads * VERTICES_PER_QUAD * VERTEX_SIZE_BYTES;
        if (requiredBytes > this.vertices.capacity()) {
            this.vertices = MemoryUtil.memRealloc(this.vertices, Math.max(requiredBytes, this.vertices.capacity() * 2));
        }
    }

    /**
     * Frees the batch memory. Subclasses free their GPU objects and call this.
     */
    @Override
    public void close() {
        MemoryUtil.memFree(this.vertices);
    }

}
