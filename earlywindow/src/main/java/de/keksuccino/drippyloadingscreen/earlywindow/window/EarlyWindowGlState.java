package de.keksuccino.drippyloadingscreen.earlywindow.window;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;

/**
 * The OpenGL state the early window touches, saved before and restored after every frame it draws on Minecraft's thread after the handoff.<br>
 * Minecraft caches its GL state (GlStateManager) and only changes what it thinks is different, so leaving anything changed would break its rendering.
 * This saves everything {@link EarlyWindowCoreRenderer}, {@link EarlyWindowFont} and the texture uploads of the early window change, which is also
 * what NeoForge's own early window restores after its frames. Keep it in sync with what those classes change.
 */
final class EarlyWindowGlState {

    private final int[] viewport = new int[4];
    private final float[] clearColor = new float[4];
    private final boolean[] colorMask = new boolean[4];
    private int program;
    private int vertexArray;
    private int arrayBuffer;
    private int activeTexture;
    private int texture2d;
    private int sampler;
    private boolean samplersSupported;
    private int drawFramebuffer;
    private int readFramebuffer;
    private int unpackBuffer;
    private int unpackAlignment;
    private int unpackRowLength;
    private int unpackSkipRows;
    private int unpackSkipPixels;
    private boolean blend;
    private int blendSrcRgb;
    private int blendDstRgb;
    private int blendSrcAlpha;
    private int blendDstAlpha;
    private int blendEquationRgb;
    private int blendEquationAlpha;
    private boolean depthTest;
    private boolean cullFace;
    private boolean scissorTest;
    private boolean stencilTest;
    private boolean colorLogicOp;

    /**
     * Saves the current state, and resets the state that would affect the early window's drawing but isn't set up by its renderer.
     */
    void save() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.viewport);
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, this.clearColor);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            for (int i = 0; i < 4; i++) {
                this.colorMask[i] = mask.get(i) != 0;
            }
        }
        this.program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        this.vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        this.arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        this.activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        this.texture2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        // A bound sampler object would override the filtering and wrapping of the early window's textures
        this.samplersSupported = GL.getCapabilities().OpenGL33;
        if (this.samplersSupported) {
            this.sampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
            GL33.glBindSampler(0, 0);
        }
        this.drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        this.readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        this.unpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        this.unpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        this.unpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        this.unpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        this.unpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        this.blend = GL11.glIsEnabled(GL11.GL_BLEND);
        this.blendSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        this.blendDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        this.blendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        this.blendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        this.blendEquationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        this.blendEquationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        this.depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        this.cullFace = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        this.scissorTest = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        this.stencilTest = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
        // Minecraft uses a color logic op for the selection of text fields
        this.colorLogicOp = GL11.glIsEnabled(GL11.GL_COLOR_LOGIC_OP);

        GL11.glDisable(GL11.GL_COLOR_LOGIC_OP);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    /**
     * Restores the state of the last {@link #save()}.
     */
    void restore() {
        GL11.glViewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);
        GL11.glClearColor(this.clearColor[0], this.clearColor[1], this.clearColor[2], this.clearColor[3]);
        GL11.glColorMask(this.colorMask[0], this.colorMask[1], this.colorMask[2], this.colorMask[3]);
        GL20.glUseProgram(this.program);
        GL30.glBindVertexArray(this.vertexArray);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.arrayBuffer);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.texture2d);
        if (this.samplersSupported) {
            GL33.glBindSampler(0, this.sampler);
        }
        GL13.glActiveTexture(this.activeTexture);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.drawFramebuffer);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.readFramebuffer);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, this.unpackBuffer);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, this.unpackAlignment);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, this.unpackRowLength);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, this.unpackSkipRows);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, this.unpackSkipPixels);
        setEnabled(GL11.GL_BLEND, this.blend);
        GL14.glBlendFuncSeparate(this.blendSrcRgb, this.blendDstRgb, this.blendSrcAlpha, this.blendDstAlpha);
        GL20.glBlendEquationSeparate(this.blendEquationRgb, this.blendEquationAlpha);
        setEnabled(GL11.GL_DEPTH_TEST, this.depthTest);
        setEnabled(GL11.GL_CULL_FACE, this.cullFace);
        setEnabled(GL11.GL_SCISSOR_TEST, this.scissorTest);
        setEnabled(GL11.GL_STENCIL_TEST, this.stencilTest);
        setEnabled(GL11.GL_COLOR_LOGIC_OP, this.colorLogicOp);
    }

    private static void setEnabled(int capability, boolean enabled) {
        if (enabled) {
            GL11.glEnable(capability);
        } else {
            GL11.glDisable(capability);
        }
    }

}
