package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.util.MinecraftOptionsFile;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextures;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowHandler;
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Drippy's early loading screen for Forge.<br><br>
 *
 * Forge only loads early window providers from its own launcher libraries, never from the mods folder. So instead of creating its own window,
 * Drippy's early window takes over the window of Forge's early loading screen as soon as Drippy's early window module gets loaded (see
 * {@link #takeOverForgeEarlyWindow(String)}), and replaces Forge's provider with itself. From then on, it draws the early loading screen into
 * that window. Once Minecraft took the window over, it keeps drawing on Minecraft's thread while Minecraft sets up mods, until Forge asks for the
 * loading overlay that follows it ({@link #loadingOverlay(Supplier, Supplier, Consumer, boolean)}). Everything that is about the game itself, like
 * that loading overlay, stays with Forge's provider.
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    /** The name of Forge's own early window provider, which is the only provider Drippy can take the window over from. */
    private static final String FORGE_PROVIDER_NAME = "fmlearlywindow";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};

    private final ImmediateWindowProvider forgeWindow;
    private final EarlyWindowGlfwWindow window = new EarlyWindowGlfwWindow();
    private Runnable ticker = EMPTY_TICK;
    private EarlyWindowRenderLoop renderLoop;

    private DrippyEarlyWindowProvider(ImmediateWindowProvider forgeWindow) {
        this.forgeWindow = forgeWindow;
    }

    /**
     * Takes the window of Forge's early loading screen over and makes Forge use Drippy's early window from now on.<br>
     * Does nothing if Forge's early loading screen is disabled or got replaced by something else.<br><br>
     *
     * Forge doesn't offer a way to replace its early window provider later, so this changes the provider of {@link ImmediateWindowHandler} and
     * the progress window tick of {@link FMLLoader} with reflection. FML's loader is an automatic module, so its private fields are accessible.
     * Needs to get called on the main thread, because GLFW only works on the main thread on macOS.
     *
     * @param launchTarget The launch target of ModLauncher, or {@code null} if it's unknown.
     */
    public static void takeOverForgeEarlyWindow(String launchTarget) throws ReflectiveOperationException {
        Field providerField = ImmediateWindowHandler.class.getDeclaredField("provider");
        providerField.setAccessible(true);
        Object currentProvider = providerField.get(null);
        if (!(currentProvider instanceof ImmediateWindowProvider forgeWindow) || !FORGE_PROVIDER_NAME.equals(forgeWindow.name())) {
            LOGGER.info("[DRIPPY LOADING SCREEN] Forge's early loading screen isn't active, so Drippy's early loading screen stays disabled.");
            return;
        }
        EarlyWindowOffscreenMode.detect(launchTarget);
        DrippyEarlyWindowProvider drippyWindow = new DrippyEarlyWindowProvider(forgeWindow);
        try {
            drippyWindow.takeOver();
        } finally {
            // Once Forge's early window handed its window over, it can't hand it to Minecraft anymore, so Drippy's provider has to do that,
            // even if something after the takeover failed
            if (drippyWindow.window.handle() != 0L) {
                providerField.set(null, drippyWindow);
                FMLLoader.progressWindowTick = drippyWindow::periodicTick;
            }
        }
        LOGGER.info("[DRIPPY LOADING SCREEN] Drippy's early loading screen took over the early window of Forge.");
    }

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    /**
     * Never gets called, because Drippy's early window takes the window of Forge's early window over instead of creating its own.
     */
    @Override
    public Runnable initialize(String[] arguments) {
        return this::periodicTick;
    }

    private void takeOver() {
        long startNanos = System.nanoTime();
        Path gameDirectory = FMLPaths.GAMEDIR.get();
        Path configDirectory = FMLPaths.CONFIGDIR.get();
        Path drippyConfigDirectory = configDirectory.resolve("drippyloadingscreen");
        EarlyLoadingOptions options = EarlyLoadingOptionsParser.load(configDirectory);
        MinecraftOptionsFile minecraftOptions = MinecraftOptionsFile.read(gameDirectory);
        int backgroundColor = options.backgroundColor(System.getenv("FML_EARLY_WINDOW_DARK") != null || minecraftOptions.darkMojangStudiosBackground());
        EarlyWindowLoadingStatus loadingStatus = new EarlyWindowLoadingStatus(drippyConfigDirectory, startNanos);
        // Textures get decoded in the background while the window gets taken over, and uploaded by the render loop once they are ready
        EarlyWindowTextures textures = new EarlyWindowTextures(gameDirectory, drippyConfigDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        textures.load(options);
        this.renderLoop = new EarlyWindowRenderLoop(this.window, options, backgroundColor, minecraftOptions, loadingStatus, textures);

        // Stops the renderer of Forge's early window and makes the GL context of its window current on this thread, like the window handoff to Minecraft
        long handle = this.forgeWindow.setupMinecraftWindow(() -> 0, () -> 0, options::windowTitle, () -> 0L);
        this.window.takeOver(handle, options.windowWidthOverride(), options.windowHeightOverride());
        this.renderLoop.start();
        this.ticker = this::pollEvents;
    }

    @Override
    public void updateFramebufferSize(IntConsumer width, IntConsumer height) {
        width.accept(this.window.framebufferWidth());
        height.accept(this.window.framebufferHeight());
    }

    /**
     * Hands the window over to Minecraft. Like Forge's own early window, the GL context stays current on Minecraft's thread, because Minecraft sets up
     * mods right after this and keeps calling {@link #periodicTick()} meanwhile, so the early window keeps drawing on that thread.
     */
    @Override
    public long setupMinecraftWindow(IntSupplier width, IntSupplier height, Supplier<String> title, LongSupplier monitor) {
        this.ticker = EMPTY_TICK;
        if (!this.renderLoop.stop(false, true)) {
            showError("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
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
     * Forge asks for the loading overlay once mods are set up. Drippy's mod renders its own loading screen in Forge's loading overlay, so the early
     * loading screen is done.
     */
    @Override
    public <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri, Consumer<Optional<Throwable>> ex, boolean fade) {
        this.renderLoop.complete();
        return this.forgeWindow.loadingOverlay(mc, ri, ex, fade);
    }

    @Override
    public void updateModuleReads(ModuleLayer layer) {
        this.forgeWindow.updateModuleReads(layer);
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

    /**
     * The window still has the GL context Forge's early window created for it.
     */
    @Override
    public String getGLVersion() {
        return this.forgeWindow.getGLVersion();
    }

    private void showError(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", true);
    }

}
