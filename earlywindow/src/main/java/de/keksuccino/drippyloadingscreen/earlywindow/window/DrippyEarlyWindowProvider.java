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
 * The window opens before Minecraft and gets handed over to Minecraft once Minecraft starts. NeoForge doesn't tick the early window after the handoff,
 * because mods get loaded while Minecraft's loading screen shows, so the early window is done once it hands the window over.
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};

    private final EarlyWindowGlfwWindow window = new EarlyWindowGlfwWindow();
    private Runnable ticker = EMPTY_TICK;
    private EarlyWindowRenderLoop renderLoop;
    private EarlyWindowLoadingStatus loadingStatus;
    private String assetsDirectory;
    private String assetIndex;
    private String neoForgeVersion = "";
    private String lastProgressLabel = "";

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
        this.window.create(size, options.windowTitle(), FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.DEBUG_OPENGL));
        this.renderLoop = new EarlyWindowRenderLoop(this.window, options, backgroundColor, minecraftOptions, this.loadingStatus, textures);
        this.renderLoop.start();
        this.ticker = this::pollEvents;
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
     * @param complete If the game start goes on after the handoff, so the last frame shows the finished progress and the startup profile gets saved.
     */
    private long takeOverGlfwWindow(boolean complete) {
        this.ticker = EMPTY_TICK;
        if (!this.renderLoop.stop(complete)) {
            crash("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
            System.exit(1);
        }
        this.window.clearCallbacks();
        GLFW.glfwMakeContextCurrent(this.window.handle());
        GLFW.glfwSwapInterval(0);
        return this.window.handle();
    }

    @Override
    public void periodicTick() {
        this.ticker.run();
    }

    private void pollEvents() {
        GLFW.glfwPollEvents();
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
     * Marks the game start as done. The early window already does that when it hands the window over to Minecraft.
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
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", true);
    }

    @Override
    public void displayFatalErrorAndExit(List<ModLoadingIssue> issues, Path modsFolder, Path logFile, Path crashReportFile) {
        long windowHandle = takeOverGlfwWindow(false);
        GL.createCapabilities();
        ErrorDisplay.fatal(windowHandle, this.assetsDirectory, this.assetIndex, issues, modsFolder, logFile, crashReportFile);
    }

}
