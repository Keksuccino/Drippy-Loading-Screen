package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.GpuTexture;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the early window with its own OpenGL context, until NeoForge hands the early window over to Minecraft.<br>
 * Only uses OpenGL 3.2 core profile features and GLSL 150, because macOS only offers core profile contexts, and Minecraft 1.20.1 and 1.21.1
 * only require OpenGL 3.2. GLSL 150 has no layout qualifiers, so the attribute locations get bound before linking.<br>
 * Has to get created, used and closed on the thread the OpenGL context of the window is current on.
 */
final class EarlyWindowGlRenderer extends EarlyWindowCoreRenderer {

    private static final int POSITION_ATTRIBUTE = 0;
    private static final int TEX_COORD_ATTRIBUTE = 1;
    private static final int COLOR_ATTRIBUTE = 2;
    private static final String VERTEX_SHADER = """
            #version 150
            in vec2 Position;
            in vec2 TexCoord;
            in vec4 Color;
            uniform vec2 ScreenSize;
            out vec2 fragmentTexCoord;
            out vec4 fragmentColor;

            void main() {
                vec2 ndc = (Position / ScreenSize) * 2.0 - 1.0;
                gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
                fragmentTexCoord = TexCoord;
                fragmentColor = Color;
            }
            """;
    private static final String FRAGMENT_SHADER = """
            #version 150
            in vec2 fragmentTexCoord;
            in vec4 fragmentColor;
            out vec4 FragmentColor;
            uniform sampler2D TextureSampler;

            void main() {
                FragmentColor = texture(TextureSampler, fragmentTexCoord) * fragmentColor;
            }
            """;

    private final EarlyWindowSdlWindow window;
    private final int shaderProgram;
    private final int vertexArray;
    private final int vertexBuffer;
    private final int screenSizeUniform;
    private final int textureSamplerUniform;
    private final GlTexture whiteTexture;
    private int framebufferWidth = 1;
    private int framebufferHeight = 1;

    EarlyWindowGlRenderer(EarlyWindowSdlWindow window) {
        this.window = window;
        int vertexShader = compileShader(GL20.GL_VERTEX_SHADER, VERTEX_SHADER);
        int fragmentShader = compileShader(GL20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
        this.shaderProgram = GL20.glCreateProgram();
        GL20.glAttachShader(this.shaderProgram, vertexShader);
        GL20.glAttachShader(this.shaderProgram, fragmentShader);
        GL20.glBindAttribLocation(this.shaderProgram, POSITION_ATTRIBUTE, "Position");
        GL20.glBindAttribLocation(this.shaderProgram, TEX_COORD_ATTRIBUTE, "TexCoord");
        GL20.glBindAttribLocation(this.shaderProgram, COLOR_ATTRIBUTE, "Color");
        GL20.glLinkProgram(this.shaderProgram);
        GL20.glDeleteShader(vertexShader);
        GL20.glDeleteShader(fragmentShader);
        if (GL20.glGetProgrami(this.shaderProgram, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String infoLog = GL20.glGetProgramInfoLog(this.shaderProgram);
            GL20.glDeleteProgram(this.shaderProgram);
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to link early-window shader: " + infoLog);
        }
        this.screenSizeUniform = GL20.glGetUniformLocation(this.shaderProgram, "ScreenSize");
        this.textureSamplerUniform = GL20.glGetUniformLocation(this.shaderProgram, "TextureSampler");

        this.vertexArray = GL30.glGenVertexArrays();
        this.vertexBuffer = GL15.glGenBuffers();
        GL30.glBindVertexArray(this.vertexArray);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vertexBuffer);
        GL20.glEnableVertexAttribArray(POSITION_ATTRIBUTE);
        GL20.glVertexAttribPointer(POSITION_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_SIZE_BYTES, 0L);
        GL20.glEnableVertexAttribArray(TEX_COORD_ATTRIBUTE);
        GL20.glVertexAttribPointer(TEX_COORD_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_SIZE_BYTES, 2L * Float.BYTES);
        GL20.glEnableVertexAttribArray(COLOR_ATTRIBUTE);
        GL20.glVertexAttribPointer(COLOR_ATTRIBUTE, 4, GL11.GL_UNSIGNED_BYTE, true, VERTEX_SIZE_BYTES, 4L * Float.BYTES);
        GL30.glBindVertexArray(0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);

        this.whiteTexture = createTexture(1, 1, Filter.NEAREST);
        ByteBuffer white = MemoryUtil.memAlloc(4);
        try {
            white.putInt(0, 0xFFFFFFFF);
            this.whiteTexture.write(white);
        } finally {
            MemoryUtil.memFree(white);
        }
    }

    /**
     * Creates a texture. Clamping keeps the edges clean, because some elements get drawn with UVs slightly outside 0 to 1.
     */
    @Override
    public GlTexture createTexture(int width, int height, Filter filter) {
        int glFilter = (filter == Filter.LINEAR) ? GL11.GL_LINEAR : GL11.GL_NEAREST;
        int textureId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, glFilter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, glFilter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return new GlTexture(textureId, width, height);
    }

    @Override
    boolean prepareFrame() {
        this.framebufferWidth = this.window.framebufferWidth();
        this.framebufferHeight = this.window.framebufferHeight();
        return true;
    }

    @Override
    int framebufferWidth() {
        return this.framebufferWidth;
    }

    @Override
    int framebufferHeight() {
        return this.framebufferHeight;
    }

    /**
     * Sets up all GL state the renderer needs, so the frame doesn't depend on what was drawn before.
     */
    @Override
    protected void startFrame(float guiWidth, float guiHeight, int backgroundColor) {
        GL11.glViewport(0, 0, this.framebufferWidth, this.framebufferHeight);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glColorMask(true, true, true, true);
        GL11.glClearColor(EarlyLoadingColors.red(backgroundColor), EarlyLoadingColors.green(backgroundColor), EarlyLoadingColors.blue(backgroundColor), 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
        GL20.glUseProgram(this.shaderProgram);
        GL30.glBindVertexArray(this.vertexArray);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vertexBuffer);
        GL20.glUniform2f(this.screenSizeUniform, guiWidth, guiHeight);
        GL20.glUniform1i(this.textureSamplerUniform, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    /**
     * Unbinds what the renderer bound and swaps the buffers of the window.
     */
    @Override
    protected void finishFrame() {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL30.glBindVertexArray(0);
        GL20.glUseProgram(0);
        this.window.swapBuffers();
    }

    @Override
    protected GpuTexture whiteTexture() {
        return this.whiteTexture;
    }

    @Override
    protected void drawBatch(GpuTexture texture, ByteBuffer vertices, int vertexCount) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, ((GlTexture) texture).id);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vertexCount);
    }

    private static int compileShader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String infoLog = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to compile early-window shader: " + infoLog);
        }
        return shader;
    }

    /**
     * Deletes the GL objects of the renderer. Textures it created stay until they get closed themselves.
     */
    @Override
    public void close() {
        GL15.glDeleteBuffers(this.vertexBuffer);
        GL30.glDeleteVertexArrays(this.vertexArray);
        GL20.glDeleteProgram(this.shaderProgram);
        this.whiteTexture.close();
        super.close();
    }

    /**
     * A texture of the OpenGL context of the early window.
     */
    static final class GlTexture implements GpuTexture {

        private final int id;
        private final int width;
        private final int height;

        private GlTexture(int id, int width, int height) {
            this.id = id;
            this.width = width;
            this.height = height;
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
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, this.width, this.height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgbaPixels);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }

        /**
         * The canvas holds ARGB ints, which GL reads as {@link GL12#GL_BGRA} with {@link GL12#GL_UNSIGNED_INT_8_8_8_8_REV} on every platform, so the
         * region gets uploaded straight out of the canvas array through the unpack row length and skip settings, without converting or copying it first.
         */
        @Override
        public void writeArgb(int[] canvas, int x, int y, int width, int height) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, this.width);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, x);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, y);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, canvas);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }

        @Override
        public ByteBuffer read() {
            ByteBuffer pixels = MemoryUtil.memAlloc(this.width * this.height * 4);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.id);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            return pixels;
        }

        @Override
        public void close() {
            GL11.glDeleteTextures(this.id);
        }

    }

}
