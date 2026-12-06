package de.keksuccino.drippyloadingscreen.earlywindow.window;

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
 * Draws textured and colored quads in GUI pixels for the early window, batched into as few draw calls as possible: quads only get flushed when the
 * texture changes or the frame ends. Solid fills use a white texture, so they batch with everything else.<br>
 * Only uses OpenGL 3.2 core profile features and GLSL 150, because macOS only offers core profile contexts, and Minecraft 1.20.1 and 1.21.1
 * only require OpenGL 3.2. GLSL 150 has no layout qualifiers, so the attribute locations get bound before linking.
 */
final class EarlyWindowCoreRenderer implements AutoCloseable {

    private static final int POSITION_ATTRIBUTE = 0;
    private static final int TEX_COORD_ATTRIBUTE = 1;
    private static final int COLOR_ATTRIBUTE = 2;
    /** Position and texture coordinate as floats, color as four normalized bytes. */
    private static final int VERTEX_SIZE_BYTES = 4 * Float.BYTES + 4;
    private static final int VERTICES_PER_QUAD = 6;
    private static final int INITIAL_QUAD_CAPACITY = 256;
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

    private final int shaderProgram;
    private final int vertexArray;
    private final int vertexBuffer;
    private final int screenSizeUniform;
    private final int textureSamplerUniform;
    private final int whiteTexture;
    private ByteBuffer vertices = MemoryUtil.memAlloc(INITIAL_QUAD_CAPACITY * VERTICES_PER_QUAD * VERTEX_SIZE_BYTES);
    private int quadCount;
    private int batchTexture;

    EarlyWindowCoreRenderer() {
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

        this.whiteTexture = GL11.glGenTextures();
        ByteBuffer white = MemoryUtil.memAlloc(4);
        try {
            white.putInt(0, 0xFFFFFFFF);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.whiteTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, white);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        } finally {
            MemoryUtil.memFree(white);
        }
    }

    /**
     * Starts a frame. Sets up all GL state the renderer needs, so the frame doesn't depend on what was drawn before.
     *
     * @param guiWidth The width of the framebuffer in GUI pixels, as float like Minecraft's GUI projection.
     */
    void beginFrame(float guiWidth, float guiHeight) {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glColorMask(true, true, true, true);
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
        GL20.glUseProgram(this.shaderProgram);
        GL30.glBindVertexArray(this.vertexArray);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vertexBuffer);
        GL20.glUniform2f(this.screenSizeUniform, Math.max(1.0f, guiWidth), Math.max(1.0f, guiHeight));
        GL20.glUniform1i(this.textureSamplerUniform, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        this.quadCount = 0;
        this.batchTexture = 0;
    }

    /**
     * Draws everything that is still batched and unbinds what the renderer bound.
     */
    void endFrame() {
        flush();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL30.glBindVertexArray(0);
        GL20.glUseProgram(0);
    }

    void fill(float x, float y, float width, float height, int argb) {
        quad(this.whiteTexture, x, y, width, height, 0.0f, 0.0f, 1.0f, 1.0f, argb);
    }

    void quad(int texture, float x, float y, float width, float height, float u0, float v0, float u1, float v1, int argb) {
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
        if (this.quadCount == 0) {
            return;
        }
        this.vertices.flip();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.batchTexture);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, this.vertices, GL15.GL_STREAM_DRAW);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, this.quadCount * VERTICES_PER_QUAD);
        this.vertices.clear();
        this.quadCount = 0;
    }

    private void ensureCapacity(int quads) {
        int requiredBytes = quads * VERTICES_PER_QUAD * VERTEX_SIZE_BYTES;
        if (requiredBytes > this.vertices.capacity()) {
            this.vertices = MemoryUtil.memRealloc(this.vertices, Math.max(requiredBytes, this.vertices.capacity() * 2));
        }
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
     * Deletes the GL objects of the renderer. Needs a current GL context of the window.
     */
    @Override
    public void close() {
        GL15.glDeleteBuffers(this.vertexBuffer);
        GL30.glDeleteVertexArrays(this.vertexArray);
        GL20.glDeleteProgram(this.shaderProgram);
        GL11.glDeleteTextures(this.whiteTexture);
        MemoryUtil.memFree(this.vertices);
    }

}
