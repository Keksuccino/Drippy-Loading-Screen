package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyWindowLaunchSize;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.earlydisplay.error.ErrorDisplay;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Drippy's early loading screen, which NeoForge shows instead of its own while the game starts.<br>
 * The window opens before Minecraft, gets handed over to Minecraft once Minecraft starts, and keeps drawing on Minecraft's thread until Drippy's
 * loading screen takes over, which calls {@link #completeProgress()}.
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};

    private final EarlyWindowGlfwWindow window = new EarlyWindowGlfwWindow();
    private Runnable ticker = EMPTY_TICK;
    private EarlyWindowRenderLoop renderLoop;
    private EarlyWindowLoadingStatus loadingStatus;
    private String windowTitle = "Minecraft";
    private String assetsDirectory;
    private String assetIndex;
    private String neoForgeVersion = "";
    private String lastProgressLabel = "";
    private boolean vulkanBackendRequested;

    @Override
    public String name() {
        return PROVIDER_NAME;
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
        this.windowTitle = options.windowTitle();
        this.assetsDirectory = arguments.get("assetsDir");
        this.assetIndex = arguments.get("assetIndex");
        this.vulkanBackendRequested = isVulkanBackendRequested(arguments, minecraftOptions);
        int backgroundColor = options.backgroundColor(System.getenv("FML_EARLY_WINDOW_DARK") != null || minecraftOptions.darkMojangStudiosBackground());
        this.loadingStatus = new EarlyWindowLoadingStatus(drippyConfigDirectory, startNanos);
        // Textures get decoded in the background while the window gets created, and uploaded by the render loop once they are ready
        EarlyWindowTextures textures = new EarlyWindowTextures(gameDirectory, drippyConfigDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        textures.load(options);

        EarlyWindowLaunchSize size = EarlyWindowLaunchSize.resolve(arguments.getArguments(), FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH),
                FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT), FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_MAXIMIZED),
                options.windowWidthOverride(), options.windowHeightOverride());
        this.window.create(size, this.windowTitle, FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.DEBUG_OPENGL));
        this.renderLoop = new EarlyWindowRenderLoop(this.window, options, backgroundColor, minecraftOptions, this.loadingStatus, textures);
        this.renderLoop.start();
        this.ticker = this::pollEvents;
    }

    /**
     * Minecraft uses its Vulkan backend if the program arguments force it, or if it's the preferred backend and the last start didn't crash.
     */
    private static boolean isVulkanBackendRequested(ProgramArgs arguments, MinecraftOptionsFile minecraftOptions) {
        String forcedBackend = arguments.get("graphicsBackend");
        if (forcedBackend != null && !forcedBackend.isBlank()) {
            return "vulkan".equals(forcedBackend.trim().toLowerCase(Locale.ROOT));
        }
        return minecraftOptions.startedCleanly() && "vulkan".equals(minecraftOptions.preferredGraphicsBackend());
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
    public long takeOverGlfwWindow() {
        return takeOverGlfwWindow(true);
    }

    /**
     * @param keepDrawing If the early window keeps drawing on the calling thread after the handoff, while Minecraft sets up mods.
     */
    private long takeOverGlfwWindow(boolean keepDrawing) {
        boolean vulkan = keepDrawing && this.vulkanBackendRequested;
        // Minecraft's Vulkan backend gets a new window without GL context, so the early window is done once it hands over
        boolean drawAfterHandoff = keepDrawing && !vulkan;
        this.ticker = EMPTY_TICK;
        if (!this.renderLoop.stop(vulkan, drawAfterHandoff)) {
            crash("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
            System.exit(1);
        }
        this.window.updateBounds();
        this.window.clearCallbacks();
        if (vulkan) {
            this.window.replaceWithVulkanWindow(this.windowTitle);
            return this.window.handle();
        }
        GLFW.glfwMakeContextCurrent(this.window.handle());
        GLFW.glfwSwapInterval(0);
        if (drawAfterHandoff) {
            this.renderLoop.continueOnCurrentThread();
            this.ticker = this::tickAfterHandoff;
        }
        return this.window.handle();
    }

    @Override
    public void periodicTick() {
        this.ticker.run();
    }

    private void pollEvents() {
        GLFW.glfwPollEvents();
    }

    private void tickAfterHandoff() {
        GLFW.glfwPollEvents();
        this.renderLoop.renderOnCurrentThread();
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
     * Drippy's loading screen calls this when it takes over from the early window, after the handoff.
     */
    @Override
    public void completeProgress() {
        this.lastProgressLabel = "";
        this.renderLoop.complete();
    }

    @Override
    public void crash(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", 1);
    }

    @Override
    public void displayFatalErrorAndExit(List<ModLoadingIssue> issues, Path modsFolder, Path logFile, Path crashReportFile) {
        long windowHandle = takeOverGlfwWindow(false);
        GL.createCapabilities();
        ErrorDisplay.fatal(windowHandle, this.assetsDirectory, this.assetIndex, issues, modsFolder, logFile, crashReportFile);
    }

}
