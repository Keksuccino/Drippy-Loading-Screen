package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryUtil;

/**
 * Dev-only frame capture of the early loading window, documented in TESTING_GUIDELINES.md in the project root.<br>
 * The hidden window of the off-screen mode has no usable default framebuffer on every platform, so capture frames get rendered into
 * an own framebuffer object and get saved as PNG files. Only active in off-screen mode, when {@value #ENV_VARIABLE} points to a directory.
 */
public final class EarlyWindowFrameCapture implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String ENV_VARIABLE = "DRIPPY_TEST_EARLY_WINDOW_CAPTURE_DIR";
    public static final String INTERVAL_ENV_VARIABLE = "DRIPPY_TEST_EARLY_WINDOW_CAPTURE_INTERVAL_MS";
    private static final long DEFAULT_CAPTURE_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2L);
    private static final int MAX_CAPTURES = 30;

    private final Path directory;
    private final long captureIntervalNanos;
    private long nextCaptureNanos;
    private int captureCount;
    private int framebuffer;
    private int colorRenderbuffer;
    private int width;
    private int height;
    private boolean capturing;

    private EarlyWindowFrameCapture(Path directory, long captureIntervalNanos) {
        this.directory = directory;
        this.captureIntervalNanos = captureIntervalNanos;
    }

    /**
     * Returns the frame capture if the off-screen mode is active and a capture directory is set, otherwise {@code null}.
     */
    public static EarlyWindowFrameCapture createIfRequested() {
        String directory = System.getenv(ENV_VARIABLE);
        if (!EarlyWindowOffscreenMode.isEnabled() || directory == null || directory.isBlank()) {
            return null;
        }
        long intervalNanos = DEFAULT_CAPTURE_INTERVAL_NANOS;
        String interval = System.getenv(INTERVAL_ENV_VARIABLE);
        if (interval != null && !interval.isBlank()) {
            try {
                intervalNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(1L, Long.parseLong(interval.trim())));
            } catch (NumberFormatException ex) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Ignoring invalid early window capture interval '{}'", interval);
            }
        }
        LOGGER.info("[DRIPPY LOADING SCREEN] Early window frames get captured to {} every {} ms", directory, TimeUnit.NANOSECONDS.toMillis(intervalNanos));
        return new EarlyWindowFrameCapture(Path.of(directory), intervalNanos);
    }

    /**
     * Binds the capture framebuffer if a capture is due, so the next frame gets rendered into it. Needs to get called before anything
     * of the frame gets rendered.
     *
     * @return If the frame gets captured. {@link #finishCapture()} has to get called after rendering it.
     */
    public boolean beginCaptureIfDue(int framebufferWidth, int framebufferHeight, long nowNanos) {
        if (this.captureCount >= MAX_CAPTURES || nowNanos < this.nextCaptureNanos) {
            return false;
        }
        this.nextCaptureNanos = nowNanos + this.captureIntervalNanos;
        ensureFramebuffer(Math.max(1, framebufferWidth), Math.max(1, framebufferHeight));
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.framebuffer);
        this.capturing = true;
        return true;
    }

    public void finishCapture() {
        if (!this.capturing) {
            return;
        }
        this.capturing = false;
        // RGB only, because blending leaves the alpha channel of the framebuffer partly transparent
        ByteBuffer pixels = MemoryUtil.memAlloc(this.width * this.height * 3);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, this.width, this.height, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, pixels);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            Files.createDirectories(this.directory);
            Path file = this.directory.resolve(String.format("early_window_%02d.png", this.captureCount));
            // OpenGL rows start at the bottom
            STBImageWrite.stbi_flip_vertically_on_write(true);
            if (STBImageWrite.stbi_write_png(file.toString(), this.width, this.height, 3, pixels, this.width * 3)) {
                LOGGER.info("[DRIPPY LOADING SCREEN] Captured early window frame: {}", file);
            } else {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to write early window frame capture: {}", file);
            }
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to capture early window frame", ex);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            MemoryUtil.memFree(pixels);
            this.captureCount++;
        }
    }

    private void ensureFramebuffer(int framebufferWidth, int framebufferHeight) {
        if (this.framebuffer != 0 && this.width == framebufferWidth && this.height == framebufferHeight) {
            return;
        }
        close();
        this.width = framebufferWidth;
        this.height = framebufferHeight;
        this.framebuffer = GL30.glGenFramebuffers();
        this.colorRenderbuffer = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, this.colorRenderbuffer);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_RGBA8, this.width, this.height);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.framebuffer);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, this.colorRenderbuffer);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    /**
     * Deletes the capture framebuffer. Needs to get called on the render thread.
     */
    @Override
    public void close() {
        if (this.framebuffer != 0) {
            GL30.glDeleteFramebuffers(this.framebuffer);
            this.framebuffer = 0;
        }
        if (this.colorRenderbuffer != 0) {
            GL30.glDeleteRenderbuffers(this.colorRenderbuffer);
            this.colorRenderbuffer = 0;
        }
    }

}
