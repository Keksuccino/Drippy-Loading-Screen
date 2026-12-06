package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingProgress;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingGuiScale;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowFrameCapture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

/**
 * Draws the early loading screen.<br><br>
 *
 * Frames get drawn by an own render thread that holds the GL context of the early window, until NeoForge hands the early window over to Minecraft.
 * Frames are limited to 60 per second, so the early window doesn't take CPU time away from loading the game.
 */
final class EarlyWindowRenderLoop {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final long FRAME_INTERVAL_NANOS = 1_000_000_000L / 60L;
    /** How long to wait for the render thread to stop, the same as NeoForge's own early window waits. */
    private static final long STOP_TIMEOUT_MILLIS = 30_000L;
    private static final long STOP_POLL_MILLIS = 10L;

    private final EarlyWindowSdlWindow window;
    private final EarlyLoadingOptions options;
    private final int backgroundColor;
    private final MinecraftOptionsFile minecraftOptions;
    private final EarlyWindowLoadingStatus loadingStatus;
    private final EarlyWindowTextures textures;
    private final EarlyLoadingRenderer<LoadedTexture> renderer = new EarlyLoadingRenderer<>();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();
    @Nullable
    private EarlyWindowCoreRenderer coreRenderer;
    @Nullable
    private EarlyWindowFont font;
    @Nullable
    private EarlyWindowCanvas canvas;
    @Nullable
    private EarlyWindowFrameCapture frameCapture;
    @Nullable
    private Thread renderThread;
    private volatile boolean running;
    private volatile boolean completeRequested;
    private long lastFrameNanos;

    EarlyWindowRenderLoop(EarlyWindowSdlWindow window, EarlyLoadingOptions options, int backgroundColor, MinecraftOptionsFile minecraftOptions, EarlyWindowLoadingStatus loadingStatus, EarlyWindowTextures textures) {
        this.window = window;
        this.options = options;
        this.backgroundColor = backgroundColor;
        this.minecraftOptions = minecraftOptions;
        this.loadingStatus = loadingStatus;
        this.textures = textures;
    }

    /**
     * Starts the render thread. The GL context of the window must not be current on any thread.
     */
    void start() {
        this.running = true;
        this.renderThread = new Thread(this::renderThreadLoop, "Drippy-EarlyWindow");
        this.renderThread.setDaemon(true);
        this.renderThread.start();
    }

    private void renderThreadLoop() {
        // Everything has to run inside the try block, so the GL context always gets released, even if something fails. Otherwise, the main thread can't destroy it.
        try {
            this.window.makeContextCurrent();
            GL.createCapabilities();
            LOGGER.info("[DRIPPY LOADING SCREEN] Early window GL info: {} GL version {}, {}", GL11.glGetString(GL11.GL_RENDERER), GL11.glGetString(GL11.GL_VERSION), GL11.glGetString(GL11.GL_VENDOR));
            initGl();
            while (this.running) {
                long frameStart = System.nanoTime();
                if (this.completeRequested) {
                    complete(frameStart);
                }
                drawFrame(frameStart, this.window.framebufferWidth(), this.window.framebufferHeight());
                this.window.swapBuffers();
                long remaining = FRAME_INTERVAL_NANOS - (System.nanoTime() - frameStart);
                if (remaining > 0L) {
                    LockSupport.parkNanos(remaining);
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[DRIPPY LOADING SCREEN] The render thread of the early window failed", throwable);
        } finally {
            try {
                closeGl();
            } catch (Throwable throwable) {
                LOGGER.error("[DRIPPY LOADING SCREEN] Failed to clean up the GL objects of the early window", throwable);
            }
            GL.setCapabilities(null);
            this.window.releaseContext();
        }
    }

    private void initGl() {
        this.coreRenderer = new EarlyWindowCoreRenderer();
        this.font = EarlyWindowFont.load(this.textures.loader());
        this.canvas = new EarlyWindowCanvas(this.coreRenderer, this.font);
        this.frameCapture = EarlyWindowFrameCapture.createIfRequested();
    }

    private void closeGl() {
        this.renderer.close();
        this.textures.close();
        if (this.font != null) {
            this.font.close();
            this.font = null;
        }
        if (this.coreRenderer != null) {
            this.coreRenderer.close();
            this.coreRenderer = null;
        }
        if (this.frameCapture != null) {
            this.frameCapture.close();
            this.frameCapture = null;
        }
        this.canvas = null;
    }

    private void drawFrame(long now, int framebufferWidth, int framebufferHeight) {
        if (this.coreRenderer == null || this.canvas == null) {
            return;
        }
        this.textures.processUploads();
        StartupStatus status = this.loadingStatus.update(now);
        float deltaSeconds = (this.lastFrameNanos == 0L) ? 0.0f : (now - this.lastFrameNanos) / 1_000_000_000f;
        this.lastFrameNanos = now;
        if (this.loadingStatus.isComplete()) {
            this.progress.complete();
        } else {
            this.progress.update(status.progress(), deltaSeconds);
        }

        int guiScale = EarlyLoadingGuiScale.calculate(framebufferWidth, framebufferHeight, this.minecraftOptions.guiScale(), this.minecraftOptions.forceUnicodeFont());
        boolean capturing = this.frameCapture != null && this.frameCapture.beginCaptureIfDue(framebufferWidth, framebufferHeight, now);
        GL11.glViewport(0, 0, framebufferWidth, framebufferHeight);
        // Like Minecraft's GUI projection, the screen size in GUI pixels isn't rounded here
        this.coreRenderer.beginFrame(framebufferWidth / (float) guiScale, framebufferHeight / (float) guiScale);
        GL11.glClearColor(EarlyLoadingColors.red(this.backgroundColor), EarlyLoadingColors.green(this.backgroundColor), EarlyLoadingColors.blue(this.backgroundColor), 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        this.canvas.setFrameNanos(now);
        Viewport viewport = Viewport.ofFramebuffer(framebufferWidth, framebufferHeight, guiScale);
        this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(this.options, viewport, this.textures.textures(), this.backgroundColor, this.progress, status, this.loadingStatus.loggerMessages(now), false, now));
        this.coreRenderer.endFrame();
        if (capturing) {
            this.frameCapture.finishCapture();
        }
    }

    /**
     * Stops the render thread and waits until it released the GL context of the window, so the window and its context can get destroyed or taken over.
     * The render thread only checks for the stop between frames, so it can need a while to stop.<br>
     * On macOS, the render thread can also wait for the main thread to update the context, so this lets SDL process its main thread work while it
     * waits (see {@link EarlyWindowSdlWindow#pumpEvents()}). Has to get called on the main thread.
     *
     * @return {@code false} if the render thread didn't stop in time and still holds the GL context.
     */
    boolean stop() {
        this.running = false;
        Thread thread = this.renderThread;
        if (thread == null) {
            return true;
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_TIMEOUT_MILLIS);
        try {
            thread.join(STOP_POLL_MILLIS);
            while (thread.isAlive() && System.nanoTime() < deadline) {
                this.window.pumpEvents();
                thread.join(STOP_POLL_MILLIS);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        this.renderThread = null;
        return !thread.isAlive();
    }

    /**
     * The game start is done. Fills the progress and saves the startup profile.
     */
    void complete() {
        if (this.renderThread != null) {
            // The render thread owns the status until it stops
            this.completeRequested = true;
            return;
        }
        complete(System.nanoTime());
    }

    private void complete(long now) {
        if (!this.loadingStatus.isComplete()) {
            LOGGER.info("[DRIPPY LOADING SCREEN] The early loading screen is done");
        }
        this.loadingStatus.complete(now);
        this.progress.complete();
    }

}
