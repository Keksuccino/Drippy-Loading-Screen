package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTexture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.neoforged.fml.earlydisplay.render.ElementShader;
import net.neoforged.fml.earlydisplay.render.backend.ELSBuffer;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderBackend;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderPass;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderPipeline;
import net.neoforged.fml.earlydisplay.render.backend.ELSTexture;
import net.neoforged.fml.earlydisplay.render.backend.TextureFormat;
import net.neoforged.fml.earlydisplay.render.backend.VertexFormat;
import net.neoforged.fml.earlydisplay.theme.ThemeColor;
import net.neoforged.fml.earlydisplay.theme.ThemeShader;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the early window on Minecraft's window after NeoForge handed the early window over to Minecraft, with the render backend Minecraft hands over.
 * The backend draws with Minecraft's graphics device, which can be OpenGL or Vulkan, so this only uses the backend and never OpenGL itself.<br>
 * Every frame gets drawn into a texture of the size of Minecraft's window surface in a single render pass, with the GUI shader of NeoForge's own early
 * window, which Minecraft can translate for every graphics backend. Then the backend presents the texture on the window.<br>
 * Has to get created, used and closed on Minecraft's thread, because the backend can't get used on other threads.
 */
final class EarlyWindowBackendRenderer extends EarlyWindowCoreRenderer {

    private static final String LABEL = "Drippy Early Window";
    private static final Set<ELSBuffer.Usage> VERTEX_BUFFER_USAGE = EnumSet.of(ELSBuffer.Usage.VERTEX, ELSBuffer.Usage.COPY_DST);
    private static final Set<ELSBuffer.Usage> SCREEN_SIZE_BUFFER_USAGE = EnumSet.of(ELSBuffer.Usage.UNIFORM, ELSBuffer.Usage.COPY_DST);
    private static final long MIN_VERTEX_BUFFER_BYTES = 16L * 1024L;

    private final ELSRenderBackend backend;
    /**
     * Quads get drawn as triangles without index buffer. NeoForge's own early window uses quads with the shared quad index buffer of Minecraft instead,
     * which doesn't exist yet when the backend gets handed over and only gets created for quad draws.
     */
    private final ELSRenderPipeline pipeline;
    private final ELSBuffer screenSizeBuffer;
    private final BackendTexture whiteTexture;
    private final List<Draw> draws = new ArrayList<>();
    private ByteBuffer frameVertices = MemoryUtil.memAlloc((int) MIN_VERTEX_BUFFER_BYTES);
    private int frameVertexCount;
    @Nullable
    private ELSBuffer vertexBuffer;
    @Nullable
    private ELSTexture target;
    private int framebufferWidth = 1;
    private int framebufferHeight = 1;
    private float guiWidth = 1.0f;
    private float guiHeight = 1.0f;
    private ThemeColor backgroundColor = ThemeColor.WHITE;

    EarlyWindowBackendRenderer(ELSRenderBackend backend) {
        this.backend = backend;
        ElementShader shader = new ElementShader("drippy_early_window", ThemeShader.DEFAULT_GUI.vertexShader(), ThemeShader.DEFAULT_GUI.fragmentShader(), null);
        this.pipeline = new ELSRenderPipeline(shader, VertexFormat.POS_TEX_COLOR, VertexFormat.Mode.TRIANGLES, ElementShader.UNIFORM_SAMPLER0, List.of(ElementShader.UNIFORM_SCREEN_SIZE));
        backend.preloadPipelines(List.of(this.pipeline));
        this.screenSizeBuffer = backend.createBuffer(LABEL + " Screen Size", SCREEN_SIZE_BUFFER_USAGE, 2L * Float.BYTES);
        this.whiteTexture = createTexture(1, 1, Filter.NEAREST);
        ByteBuffer white = MemoryUtil.memAlloc(4);
        try {
            white.putInt(0, 0xFFFFFFFF);
            this.whiteTexture.write(white);
        } finally {
            MemoryUtil.memFree(white);
        }
        // Minecraft's window has the size of the early window, until the backend reports the size of its surface
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            if (SDLVideo.SDL_GetWindowSizeInPixels(backend.getWindowHandle(), width, height)) {
                onFramebufferResize(width.get(0), height.get(0));
            }
        }
    }

    @Override
    public BackendTexture createTexture(int width, int height, Filter filter) {
        return new BackendTexture(this.backend, this.backend.createTexture(LABEL + " Texture", width, height, TextureFormat.RGBA8_UNORM, filter == Filter.LINEAR));
    }

    /**
     * Starts a frame of Minecraft's window surface. The backend only reports the surface size when it changes, and nothing pumps window events until
     * Minecraft's first frame, so the size stays the same in between.
     */
    @Override
    boolean prepareFrame() {
        return this.backend.startFrame(this::onFramebufferResize);
    }

    private void onFramebufferResize(int width, int height) {
        // A minimized window has no size, so the frame keeps its last one
        if (width > 0 && height > 0) {
            this.framebufferWidth = width;
            this.framebufferHeight = height;
        }
    }

    @Override
    int framebufferWidth() {
        return this.framebufferWidth;
    }

    @Override
    int framebufferHeight() {
        return this.framebufferHeight;
    }

    @Override
    protected void startFrame(float guiWidth, float guiHeight, int backgroundColor) {
        if (this.target == null || this.target.width() != this.framebufferWidth || this.target.height() != this.framebufferHeight) {
            if (this.target != null) {
                this.target.close();
                this.target = null;
            }
            this.target = this.backend.createTexture(LABEL + " Frame", this.framebufferWidth, this.framebufferHeight, TextureFormat.RGBA8_UNORM, false);
        }
        this.guiWidth = guiWidth;
        this.guiHeight = guiHeight;
        this.backgroundColor = ThemeColor.ofArgb(backgroundColor | 0xFF000000);
        this.frameVertices.clear();
        this.frameVertexCount = 0;
        this.draws.clear();
    }

    /**
     * The batches only get collected while the frame gets built, because the backend can't write textures while a render pass is open, and animated
     * textures write their new frame while they get drawn.
     */
    @Override
    protected void drawBatch(GpuTexture texture, ByteBuffer vertices, int vertexCount) {
        int requiredBytes = this.frameVertices.position() + vertices.remaining();
        if (requiredBytes > this.frameVertices.capacity()) {
            this.frameVertices = MemoryUtil.memRealloc(this.frameVertices, Math.max(requiredBytes, this.frameVertices.capacity() * 2));
        }
        this.draws.add(new Draw(((BackendTexture) texture).texture, this.frameVertexCount, vertexCount));
        this.frameVertices.put(vertices);
        this.frameVertexCount += vertexCount;
    }

    /**
     * Draws all batches in one render pass and presents the frame. A frame the backend started always gets presented, even if drawing it fails,
     * because Minecraft can't start its own frames while the surface of its window still belongs to an unfinished frame.
     */
    @Override
    protected void finishFrame() {
        ELSTexture frame = this.target;
        if (frame == null) {
            return;
        }
        try {
            drawFrame(frame);
        } finally {
            this.backend.presentTexture(frame, this.backgroundColor, frame.width(), frame.height());
        }
    }

    private void drawFrame(ELSTexture frame) {
        ELSBuffer vertices = null;
        if (!this.draws.isEmpty()) {
            this.frameVertices.flip();
            vertices = ensureVertexBuffer(this.frameVertices.remaining());
            this.backend.writeToBuffer(vertices.slice(0, this.frameVertices.remaining()), this.frameVertices);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer screenSize = stack.malloc(2 * Float.BYTES);
                screenSize.putFloat(0, this.guiWidth).putFloat(Float.BYTES, this.guiHeight);
                this.backend.writeToBuffer(this.screenSizeBuffer.slice(), screenSize);
            }
        }
        try (ELSRenderPass pass = this.backend.createRenderPass(LABEL, frame, this.backgroundColor)) {
            pass.setViewport(0, 0, frame.width(), frame.height());
            if (vertices == null) {
                return;
            }
            pass.bindUniform(ElementShader.UNIFORM_SCREEN_SIZE, this.screenSizeBuffer);
            pass.bindVertexBuffer(vertices.slice());
            pass.bindPipeline(this.pipeline);
            for (Draw draw : this.draws) {
                // Every draw has a texture, because the shader samples one for solid fills too
                pass.bindTexture(ElementShader.UNIFORM_SAMPLER0, draw.texture());
                pass.draw(draw.firstVertex(), draw.vertexCount());
            }
        }
    }

    private ELSBuffer ensureVertexBuffer(long requiredBytes) {
        if (this.vertexBuffer == null || this.vertexBuffer.size() < requiredBytes) {
            long size = Math.max(MIN_VERTEX_BUFFER_BYTES, (this.vertexBuffer != null) ? this.vertexBuffer.size() : 0L);
            while (size < requiredBytes) {
                size *= 2L;
            }
            if (this.vertexBuffer != null) {
                this.vertexBuffer.close();
            }
            this.vertexBuffer = this.backend.createBuffer(LABEL + " Vertices", VERTEX_BUFFER_USAGE, size);
        }
        return this.vertexBuffer;
    }

    @Override
    protected GpuTexture whiteTexture() {
        return this.whiteTexture;
    }

    /**
     * Frees the GPU objects of the renderer. Textures created by the renderer stay until they get closed themselves. The backend stays open, because
     * it belongs to whoever got it from Minecraft.
     */
    @Override
    public void close() {
        this.whiteTexture.close();
        if (this.target != null) {
            this.target.close();
            this.target = null;
        }
        if (this.vertexBuffer != null) {
            this.vertexBuffer.close();
            this.vertexBuffer = null;
        }
        this.screenSizeBuffer.close();
        MemoryUtil.memFree(this.frameVertices);
        super.close();
    }

    /**
     * Converts a region of an ARGB canvas to RGBA bytes at the same position of a buffer that has the size of the canvas.
     *
     * @param target 4 bytes per pixel, in little endian byte order.
     */
    static void copyArgbAsRgba(int[] canvas, int canvasWidth, int x, int y, int width, int height, ByteBuffer target) {
        for (int row = y; row < y + height; row++) {
            int index = row * canvasWidth + x;
            int end = index + width;
            for (; index < end; index++) {
                int argb = canvas[index];
                // In little endian, the int ABGR gets stored as the bytes R, G, B, A
                target.putInt(index * 4, (argb & 0xFF00FF00) | ((argb >>> 16) & 0xFF) | ((argb & 0xFF) << 16));
            }
        }
    }

    /**
     * A texture of the render backend.
     */
    static final class BackendTexture implements GpuTexture {

        private final ELSRenderBackend backend;
        private final ELSTexture texture;
        /** The pixels of ARGB writes as RGBA, because the backend can only write whole textures. */
        @Nullable
        private ByteBuffer argbWrites;

        private BackendTexture(ELSRenderBackend backend, ELSTexture texture) {
            this.backend = backend;
            this.texture = texture;
        }

        @Override
        public int width() {
            return this.texture.width();
        }

        @Override
        public int height() {
            return this.texture.height();
        }

        @Override
        public void write(ByteBuffer rgbaPixels) {
            this.backend.writeToTexture(this.texture, rgbaPixels);
        }

        /**
         * Only converts the region, but writes the whole texture, because the backend has no partial writes.
         */
        @Override
        public void writeArgb(int[] canvas, int x, int y, int width, int height) {
            if (this.argbWrites == null) {
                this.argbWrites = MemoryUtil.memCalloc(this.texture.width() * this.texture.height() * 4).order(ByteOrder.LITTLE_ENDIAN);
            }
            copyArgbAsRgba(canvas, this.texture.width(), x, y, width, height, this.argbWrites);
            this.backend.writeToTexture(this.texture, this.argbWrites.clear());
        }

        @Override
        public ByteBuffer read() {
            throw new UnsupportedOperationException("[DRIPPY LOADING SCREEN] The render backend can't read textures back!");
        }

        @Override
        public void close() {
            this.texture.close();
            if (this.argbWrites != null) {
                MemoryUtil.memFree(this.argbWrites);
                this.argbWrites = null;
            }
        }

    }

    private record Draw(ELSTexture texture, int firstVertex, int vertexCount) {
    }

}
