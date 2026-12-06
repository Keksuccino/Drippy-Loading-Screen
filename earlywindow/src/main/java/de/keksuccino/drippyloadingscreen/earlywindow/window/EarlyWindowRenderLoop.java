package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingProgress;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingGuiScale;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowFrameCapture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderBackend;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

/**
 * Draws the early loading screen.<br><br>
 *
 * Until NeoForge hands the early window over to Minecraft, frames get drawn by an own render thread that holds the GL context of the early window.
 * At the handover, the early window gets destroyed and Minecraft hands over its render backend. Minecraft's thread keeps calling the early window
 * while it sets up mods ({@link #renderOnCurrentThread()}), and frames get drawn on that thread onto Minecraft's window, through the backend. That is
 * the same as NeoForge's own early window does it, so the window never freezes while mods load. The textures and the loading status move over, so
 * the progress and animations go on where they were.<br>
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
    private volatile boolean keepTexturesOnStop;
    private boolean renderingOnCurrentThread;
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
                drawFrame(frameStart);
                long remaining = FRAME_INTERVAL_NANOS - (System.nanoTime() - frameStart);
                if (remaining > 0L) {
                    LockSupport.parkNanos(remaining);
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[DRIPPY LOADING SCREEN] The render thread of the early window failed", throwable);
        } finally {
            try {
                if (this.keepTexturesOnStop) {
                    closeGlKeepingTextures();
                } else {
                    closeGraphics();
                }
            } catch (Throwable throwable) {
                LOGGER.error("[DRIPPY LOADING SCREEN] Failed to clean up the GL objects of the early window", throwable);
            }
            GL.setCapabilities(null);
            this.window.releaseContext();
        }
    }

    private void initGl() {
        EarlyWindowGlRenderer glRenderer = new EarlyWindowGlRenderer(this.window);
        this.coreRenderer = glRenderer;
        this.font = EarlyWindowFont.load(this.textures.loader(), glRenderer);
        this.canvas = new EarlyWindowCanvas(glRenderer, this.font);
        this.frameCapture = EarlyWindowFrameCapture.createIfRequested();
    }

    /**
     * Frees everything the early loading screen draws with. Has to get called on the thread that draws the early window.
     */
    private void closeGraphics() {
        this.renderer.close();
        this.textures.close();
        if (this.font != null) {
            this.font.close();
            this.font = null;
        }
        closeCoreRenderer();
    }

    /**
     * Frees the GL objects of the early window, but takes the textures off the GPU instead of deleting them, so they can move to the render backend
     * Minecraft hands over.
     */
    private void closeGlKeepingTextures() {
        try {
            this.textures.moveOffGpu();
            if (this.font != null) {
                this.font.moveOffGpu();
            }
        } finally {
            closeCoreRenderer();
        }
    }

    private void closeCoreRenderer() {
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

    private void drawFrame(long now) {
        EarlyWindowCoreRenderer core = this.coreRenderer;
        EarlyWindowCanvas currentCanvas = this.canvas;
        if (core == null || currentCanvas == null) {
            return;
        }
        this.textures.processUploads(core);
        StartupStatus status = this.loadingStatus.update(now);
        float deltaSeconds = (this.lastFrameNanos == 0L) ? 0.0f : (now - this.lastFrameNanos) / 1_000_000_000f;
        this.lastFrameNanos = now;
        if (this.loadingStatus.isComplete()) {
            this.progress.complete();
        } else {
            this.progress.update(status.progress(), deltaSeconds);
        }
        if (!core.prepareFrame()) {
            return;
        }

        int framebufferWidth = core.framebufferWidth();
        int framebufferHeight = core.framebufferHeight();
        int guiScale = EarlyLoadingGuiScale.calculate(framebufferWidth, framebufferHeight, this.minecraftOptions.guiScale(), this.minecraftOptions.forceUnicodeFont());
        boolean capturing = this.frameCapture != null && this.frameCapture.beginCaptureIfDue(framebufferWidth, framebufferHeight, now);
        // Like Minecraft's GUI projection, the screen size in GUI pixels isn't rounded here
        core.beginFrame(framebufferWidth / (float) guiScale, framebufferHeight / (float) guiScale, this.backgroundColor);
        try {
            currentCanvas.setFrameNanos(now);
            Viewport viewport = Viewport.ofFramebuffer(framebufferWidth, framebufferHeight, guiScale);
            this.renderer.render(currentCanvas, new EarlyLoadingRenderer.Frame<>(this.options, viewport, this.textures.textures(), this.backgroundColor, this.progress, status, this.loadingStatus.loggerMessages(now), false, now));
        } finally {
            // A started frame always has to get finished, see EarlyWindowBackendRenderer#finishFrame()
            core.endFrame();
        }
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
     * @param keepTextures If the textures should move to the render backend Minecraft hands over, instead of getting deleted.
     * @return {@code false} if the render thread didn't stop in time and still holds the GL context.
     */
    boolean stop(boolean keepTextures) {
        this.keepTexturesOnStop = keepTextures;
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
     * Continues drawing on the current thread, onto Minecraft's window with the render backend Minecraft handed over. Needs a render thread that
     * stopped and kept its textures. Has to get called on Minecraft's thread.
     *
     * @return If the early window keeps drawing. It doesn't if the game start is done already or the render thread failed.
     */
    boolean continueWithBackend(ELSRenderBackend backend) {
        if (this.font == null || this.loadingStatus.isComplete()) {
            return false;
        }
        EarlyWindowBackendRenderer backendRenderer = new EarlyWindowBackendRenderer(backend);
        this.coreRenderer = backendRenderer;
        this.font.moveToGpu(backendRenderer);
        this.textures.moveToGpu(backendRenderer);
        this.canvas = new EarlyWindowCanvas(backendRenderer, this.font);
        this.renderingOnCurrentThread = true;
        LOGGER.info("[DRIPPY LOADING SCREEN] The early loading screen keeps drawing on Minecraft's window ({} render backend) until Minecraft's loading screen takes over", backend.name());
        return true;
    }

    /**
     * Draws a frame on the current thread after the handover, if one is due. Minecraft calls this regularly while it sets up mods.
     */
    void renderOnCurrentThread() {
        if (!this.renderingOnCurrentThread) {
            return;
        }
        long now = System.nanoTime();
        if (now - this.lastFrameNanos < FRAME_INTERVAL_NANOS) {
            return;
        }
        try {
            drawFrame(now);
        } catch (RuntimeException ex) {
            // Minecraft keeps loading without the early loading screen, instead of crashing because of it
            LOGGER.error("[DRIPPY LOADING SCREEN] The early loading screen failed to draw on Minecraft's window, so it stops drawing", ex);
            this.renderingOnCurrentThread = false;
            try {
                closeGraphics();
            } catch (RuntimeException closeFailure) {
                LOGGER.error("[DRIPPY LOADING SCREEN] Failed to clean up the early loading screen", closeFailure);
            }
        }
    }

    /**
     * Stops drawing after the handover and frees everything the early loading screen drew with. Has to get called on Minecraft's thread.
     */
    void stopDrawing() {
        this.renderingOnCurrentThread = false;
        closeGraphics();
    }

    /**
     * The game start is done. Fills the progress, saves the startup profile and, after the handover, stops drawing, because Minecraft draws its own
     * loading screen from now on.
     */
    void complete() {
        if (this.renderThread != null) {
            // The render thread owns the status until it stops
            this.completeRequested = true;
            return;
        }
        complete(System.nanoTime());
        stopDrawing();
    }

    private void complete(long now) {
        if (!this.loadingStatus.isComplete()) {
            LOGGER.info("[DRIPPY LOADING SCREEN] The early loading screen is done");
        }
        this.loadingStatus.complete(now);
        this.progress.complete();
    }

}
