package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyWindowLaunchSize;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.earlydisplay.error.ErrorDisplay;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderBackend;
import net.neoforged.fml.earlydisplay.render.backend.opengl.GlRenderer;
import net.neoforged.fml.loading.EarlyLoadingScreenController.WindowState;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLMessageBox;

/**
 * Drippy's early loading screen, which NeoForge shows instead of its own while the game starts.<br>
 * The early window opens before Minecraft. Once Minecraft created its own window, NeoForge hands the early loading screen over to Minecraft: the early
 * window gets destroyed, and the early loading screen keeps drawing on Minecraft's window with the render backend Minecraft hands over, on Minecraft's
 * thread, until NeoForge closes it right before Minecraft's own loading screen shows up ({@link #close()}).
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};

    @Nullable
    private EarlyWindowSdlWindow window;
    private Runnable ticker = EMPTY_TICK;
    private EarlyWindowRenderLoop renderLoop;
    private EarlyWindowLoadingStatus loadingStatus;
    @Nullable
    private Supplier<Object> renderBackendSupplier;
    @Nullable
    private ELSRenderBackend renderBackend;
    private boolean closed;
    private String assetsDirectory;
    private String assetIndex;
    private String neoForgeVersion = "";
    private String lastProgressLabel = "";

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean isSupportedEnvironment() {
        // Like NeoForge's own early window, which doesn't run in CI environments either
        if (System.getenv("CI") != null) {
            LOGGER.info("[DRIPPY LOADING SCREEN] Detected CI environment, disabling the early window.");
            return false;
        }
        return true;
    }

    @Override
    public void initialize(ProgramArgs arguments) {
        long startNanos = System.nanoTime();
        EarlyWindowOffscreenMode.detect();
        Path gameDirectory = FMLPaths.GAMEDIR.get();
        Path configDirectory = FMLPaths.CONFIGDIR.get();
        Path drippyConfigDirectory = configDirectory.resolve("drippyloadingscreen");
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.load(configDirectory);
        MinecraftOptionsFile minecraftOptions = MinecraftOptionsFile.read(gameDirectory);
        this.assetsDirectory = arguments.get("assetsDir");
        this.assetIndex = arguments.get("assetIndex");
        int backgroundColor = options.backgroundColor(System.getenv("FML_EARLY_WINDOW_DARK") != null || minecraftOptions.darkMojangStudiosBackground());
        this.loadingStatus = new EarlyWindowLoadingStatus(drippyConfigDirectory, startNanos);
        // Textures get decoded in the background while the window gets created, and uploaded by the render loop once they are ready
        EarlyWindowTextures textures = new EarlyWindowTextures(gameDirectory, drippyConfigDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        textures.load(options);

        EarlyWindowLaunchSize size = EarlyWindowLaunchSize.resolve(arguments.getArguments(), FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH),
                FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT), FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_MAXIMIZED),
                options.windowWidthOverride(), options.windowHeightOverride());
        // Off-screen test clients stay windowed, like the game window in that mode
        this.window = EarlyWindowSdlWindow.create(options.windowTitle(), size.width(), size.height(), size.maximized() && !EarlyWindowOffscreenMode.isEnabled());
        this.renderLoop = new EarlyWindowRenderLoop(this.window, options, backgroundColor, minecraftOptions, this.loadingStatus, textures);
        this.renderLoop.start();
        this.ticker = this.window::pollEvents;
    }

    @Override
    public void setMinecraftVersion(String version) {
        // The early window doesn't show the Minecraft version
    }

    @Override
    public void setNeoForgeVersion(String version) {
        if (version == null || Objects.equals(this.neoForgeVersion, version)) {
            return;
        }
        this.neoForgeVersion = version;
        StartupNotificationManager.modLoaderConsumer().ifPresent(consumer -> consumer.accept("Starting NeoForge " + version));
    }

    @Override
    public void stopEventPolling() {
        if (this.window != null) {
            this.window.stopEventPolling();
        }
    }

    /**
     * Destroys the early window, because Minecraft has its own window, and keeps drawing on Minecraft's window with the render backend Minecraft
     * hands over, whenever Minecraft calls {@link #periodicTick()}.
     */
    @Override
    public WindowState handOverToMinecraft(Supplier<Object> renderBackend) {
        this.renderBackendSupplier = renderBackend;
        stopRenderThread(true);
        WindowState state = this.window.captureState();
        this.window.destroy();
        this.window = null;
        try {
            if (this.renderLoop.continueWithBackend(renderBackend())) {
                this.ticker = this.renderLoop::renderOnCurrentThread;
            }
        } catch (RuntimeException ex) {
            // Minecraft keeps loading without the early loading screen, instead of crashing because of it
            LOGGER.error("[DRIPPY LOADING SCREEN] The early loading screen can't draw on Minecraft's window, so it stops drawing", ex);
        }
        return state;
    }

    /**
     * Stops the render thread of the early window, see {@link EarlyWindowRenderLoop#stop(boolean)}. Destroying the GL context while the render thread
     * still has it makes the game crash, so this shows an error and exits instead if the render thread is stuck.
     */
    private void stopRenderThread(boolean keepTextures) {
        this.ticker = EMPTY_TICK;
        if (!this.renderLoop.stop(keepTextures)) {
            crash("The early loading screen seems stuck and can't hand over to Minecraft.");
            System.exit(1);
        }
    }

    /**
     * The render backend Minecraft hands over. Every call of its supplier creates a new backend, so it only gets called once.
     */
    private ELSRenderBackend renderBackend() {
        if (this.renderBackend == null) {
            this.renderBackend = (ELSRenderBackend) Objects.requireNonNull(this.renderBackendSupplier).get();
        }
        return this.renderBackend;
    }

    @Override
    public void periodicTick() {
        this.ticker.run();
    }

    @Override
    public void updateProgress(String label) {
        if (label == null) {
            return;
        }
        String sanitized = label.trim();
        if (sanitized.isEmpty() || sanitized.equals(this.lastProgressLabel)) {
            return;
        }
        this.lastProgressLabel = sanitized;
        this.loadingStatus.offerLabel(sanitized);
        StartupNotificationManager.modLoaderConsumer().ifPresent(consumer -> consumer.accept(sanitized));
    }

    /**
     * Drippy's loading screen calls this when it takes over from the early loading screen. NeoForge itself never calls it, and usually closes the
     * early loading screen right before ({@link #close()}).
     */
    @Override
    public void completeProgress() {
        this.lastProgressLabel = "";
        this.renderLoop.complete();
    }

    /**
     * NeoForge closes the early loading screen when mods are set up, right before Minecraft's own loading screen shows up. Saves the startup profile
     * and frees everything the early loading screen drew with, including the render backend Minecraft handed over.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.lastProgressLabel = "";
        this.renderLoop.complete();
        if (this.renderBackend != null) {
            this.renderBackend.close();
        }
    }

    @Override
    public void crash(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        if (!SDLMessageBox.SDL_ShowSimpleMessageBox(SDLMessageBox.SDL_MESSAGEBOX_ERROR, "Drippy Loading Screen", message, 0L)) {
            LOGGER.error("[DRIPPY LOADING SCREEN] Failed to show the early window crash dialog: {}", SDLError.SDL_GetError());
        }
    }

    /**
     * Shows NeoForge's fatal error screen and exits the game. Before the handover, the error screen takes the early window over with NeoForge's own
     * OpenGL backend, which needs its own context. After the handover, it renders on Minecraft's window with the render backend Minecraft handed over,
     * like NeoForge's own early window does.
     */
    @Override
    public void displayFatalErrorAndExit(List<ModLoadingIssue> issues, Path modsFolder, Path logFile, Path crashReportFile) {
        ELSRenderBackend backend;
        if (this.window != null) {
            stopRenderThread(false);
            this.window.destroyGlContext();
            backend = GlRenderer.setupBackend(this.window.handle());
        } else {
            this.ticker = EMPTY_TICK;
            this.renderLoop.stopDrawing();
            backend = renderBackend();
        }
        ErrorDisplay.fatal(backend, this.assetsDirectory, this.assetIndex, issues, modsFolder, logFile, crashReportFile);
    }

}
