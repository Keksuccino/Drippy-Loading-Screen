package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyWindowLaunchSize;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.overlay.EarlyWindowLoadingOverlayFactory;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Drippy's early loading screen, which NeoForge shows instead of its own while the game starts.<br>
 * The window opens before Minecraft, gets handed over to Minecraft once Minecraft starts, and keeps drawing on Minecraft's thread while Minecraft sets
 * up mods, until NeoForge asks for the loading overlay that follows it ({@link #loadingOverlay(Supplier, Supplier, Consumer, boolean)}).
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};

    private final EarlyWindowGlfwWindow window = new EarlyWindowGlfwWindow();
    private Runnable ticker = EMPTY_TICK;
    private EarlyWindowRenderLoop renderLoop;
    private EarlyWindowLoadingOverlayFactory overlayFactory;
    private String glVersion = "3.2";

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public Runnable initialize(String[] arguments) {
        long startNanos = System.nanoTime();
        EarlyWindowOffscreenMode.detect(arguments);
        Path gameDirectory = FMLPaths.GAMEDIR.get();
        Path configDirectory = FMLPaths.CONFIGDIR.get();
        Path drippyConfigDirectory = configDirectory.resolve("drippyloadingscreen");
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.load(configDirectory);
        MinecraftOptionsFile minecraftOptions = MinecraftOptionsFile.read(gameDirectory);
        int backgroundColor = options.backgroundColor(System.getenv("FML_EARLY_WINDOW_DARK") != null || minecraftOptions.darkMojangStudiosBackground());
        EarlyWindowLoadingStatus loadingStatus = new EarlyWindowLoadingStatus(drippyConfigDirectory, startNanos);
        // Textures get decoded in the background while the window gets created, and uploaded by the render loop once they are ready
        EarlyWindowTextures textures = new EarlyWindowTextures(gameDirectory, drippyConfigDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        textures.load(options);

        EarlyWindowLaunchSize size = EarlyWindowLaunchSize.resolve(arguments, FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH),
                FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT), FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_MAXIMIZED),
                options.windowWidthOverride(), options.windowHeightOverride());
        this.window.create(size, options.windowTitle());
        this.glVersion = this.window.glVersion();
        this.renderLoop = new EarlyWindowRenderLoop(this.window, options, backgroundColor, minecraftOptions, loadingStatus, textures);
        this.renderLoop.start();
        this.ticker = this::pollEvents;
        return this::periodicTick;
    }

    @Override
    public void updateFramebufferSize(IntConsumer width, IntConsumer height) {
        width.accept(this.window.framebufferWidth());
        height.accept(this.window.framebufferHeight());
    }

    /**
     * Hands the window over to Minecraft. Like NeoForge's own early window, the GL context stays current on Minecraft's thread, because Minecraft sets up
     * mods right after this and keeps calling {@link #periodicTick()} meanwhile, so the early window keeps drawing on that thread.
     */
    @Override
    public long setupMinecraftWindow(IntSupplier width, IntSupplier height, Supplier<String> title, LongSupplier monitor) {
        this.ticker = EMPTY_TICK;
        if (!this.renderLoop.stop(false, true)) {
            crash("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
            System.exit(1);
        }
        this.window.updateBounds();
        this.window.clearCallbacks();
        long handle = this.window.handle();
        GLFW.glfwMakeContextCurrent(handle);
        GLFW.glfwSetWindowTitle(handle, title.get());
        GLFW.glfwSwapInterval(0);
        this.renderLoop.continueOnCurrentThread();
        this.ticker = this::tickAfterHandoff;
        return handle;
    }

    @Override
    public boolean positionWindow(Optional<Object> monitor, IntConsumer widthSetter, IntConsumer heightSetter, IntConsumer xSetter, IntConsumer ySetter) {
        widthSetter.accept(this.window.windowWidth());
        heightSetter.accept(this.window.windowHeight());
        xSetter.accept(this.window.windowX());
        ySetter.accept(this.window.windowY());
        return true;
    }

    /**
     * NeoForge asks for the loading overlay once mods are set up. That is where Drippy's loading screen takes over, so the early loading screen is done.
     */
    @Override
    public <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri, Consumer<Optional<Throwable>> ex, boolean fade) {
        this.renderLoop.complete();
        EarlyWindowLoadingOverlayFactory factory = this.overlayFactory;
        if (factory == null) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Loading overlay is not available yet!");
        }
        return () -> {
            @SuppressWarnings("unchecked")
            T overlay = (T) factory.create(mc.get(), ri.get(), ex, fade);
            return overlay;
        };
    }

    @Override
    public void updateModuleReads(ModuleLayer layer) {
        this.overlayFactory = EarlyWindowLoadingOverlayFactory.resolve(Thread.currentThread().getContextClassLoader());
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
    public String getGLVersion() {
        return this.glVersion;
    }

    @Override
    public void crash(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", true);
    }

}
