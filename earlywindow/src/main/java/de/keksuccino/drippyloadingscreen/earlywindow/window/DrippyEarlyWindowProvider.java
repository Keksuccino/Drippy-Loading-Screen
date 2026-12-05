package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptionsParser;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingProgress;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingTextures;
import de.keksuccino.drippyloadingscreen.earlyshared.sync.EarlyWindowReferenceSizeStore;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowFrameCapture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraftforge.fml.loading.FMLConfig;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowHandler;
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import net.minecraftforge.fml.loading.progress.ProgressMeter;
import net.minecraftforge.fml.loading.progress.StartupNotificationManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Drippy's early loading window for Forge.<br><br>
 *
 * Forge only loads early window providers from its own launcher libraries, never from the mods folder. So instead of creating its own window,
 * Drippy's early window takes over the window of Forge's early loading screen as soon as Drippy's early window module gets loaded (see
 * {@link #takeOverForgeEarlyWindow(String)}), and replaces Forge's provider with itself. From then on, it renders the early loading screen into
 * that window, until Minecraft takes the window over. Everything that is about the game itself, like the loading overlay that follows the early
 * window, stays with Forge's provider.
 */
public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    /** The name of Forge's own early window provider, which is the only provider Drippy can take the window over from. */
    private static final String FORGE_PROVIDER_NAME = "fmlearlywindow";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};
    private static final String MOJANG_LOGO_PATH = "assets/minecraft/textures/gui/title/mojangstudios.png";
    private static final boolean LOGGER_DEBUG_MODE = false;
    private static final int LOGGER_DEBUG_MAX_MESSAGES = 12;
    private static final long LOGGER_DEBUG_MESSAGE_INTERVAL_NANOS = 2_000_000_000L;
    private static final String[] LOGGER_DEBUG_MESSAGE_POOL = {
            "Initializing Drippy Early Window renderer...",
            "Connecting to Forge loading pipeline",
            "Registering FancyMenu compatibility hooks",
            "Preparing APNG decoder",
            "Waiting for Minecraft bootstrap",
            "Completing early window handoff"
    };
    private static final Duration WEB_TEXTURE_TIMEOUT = Duration.ofSeconds(20);
    private static final long RENDER_THREAD_STOP_TIMEOUT_MILLIS = 30_000L;

    private final ImmediateWindowProvider forgeWindow;
    private long window;
    private volatile boolean running;
    private int windowWidth;
    private int windowHeight;
    private int baseWindowWidth = 1;
    private int baseWindowHeight = 1;
    private int framebufferWidth;
    private int framebufferHeight;
    private int windowX;
    private int windowY;
    private Runnable ticker = EMPTY_TICK;
    private Thread renderThread;
    private GLCapabilities renderCapabilities;
    private EarlyWindowCoreRenderer coreRenderer;
    private EarlyWindowCanvas canvas;
    private EarlyWindowFrameCapture frameCapture;
    private final ConcurrentLinkedQueue<PendingTextureUpload> pendingWebTextures = new ConcurrentLinkedQueue<>();
    private HttpClient httpClient;

    private Path gameDirectory;
    private Path drippyConfigDirectory;
    private EarlyLoadingOptions options = EarlyLoadingOptionsParser.parse(Map.of());
    private int backgroundColor = EarlyLoadingColors.MOJANG_RED;
    private EarlyWindowTextureLoader textureLoader;

    private final EarlyLoadingTextures<LoadedTexture> textures = new EarlyLoadingTextures<>();
    private final EarlyLoadingRenderer<LoadedTexture> renderer = new EarlyLoadingRenderer<>();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();
    private final List<LoggerMessage> loggerMessages = new ArrayList<>();
    private final List<DebugLoggerMessage> loggerDebugMessages = new ArrayList<>();
    private long lastDebugMessageNanos;
    private long lastProgressSampleNanos;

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
            if (drippyWindow.window != 0L) {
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
        this.gameDirectory = FMLPaths.GAMEDIR.get();
        this.textureLoader = new EarlyWindowTextureLoader(this.gameDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        Path configDir = FMLPaths.CONFIGDIR.get();
        this.drippyConfigDirectory = configDir.resolve("drippyloadingscreen");
        this.options = EarlyLoadingOptionsParser.load(configDir);
        this.backgroundColor = this.options.backgroundColor(isDarkMojangBackground());

        // Stops the renderer of Forge's early window and makes the GL context of its window current on this thread, like the window handoff to Minecraft
        this.window = this.forgeWindow.setupMinecraftWindow(() -> 0, () -> 0, this.options::windowTitle, () -> 0L);
        GLFW.glfwMakeContextCurrent(0L);
        EarlyWindowOffscreenMode.hideTakenOverWindow(this.window);
        applyWindowSize();
        updateWindowBounds();
        updateFramebufferFromWindow();
        GLFW.glfwSetFramebufferSizeCallback(this.window, (handle, width, height) -> {
            this.framebufferWidth = Math.max(1, width);
            this.framebufferHeight = Math.max(1, height);
        });
        GLFW.glfwSetWindowSizeCallback(this.window, (handle, width, height) -> {
            this.windowWidth = Math.max(1, width);
            this.windowHeight = Math.max(1, height);
        });
        GLFW.glfwSetWindowPosCallback(this.window, (handle, x, y) -> {
            this.windowX = x;
            this.windowY = y;
        });

        this.running = true;
        startRenderThread();
        this.ticker = this::pollEvents;
    }

    /**
     * The layout scales relative to the window size of Forge's config, or to Drippy's window size if it overrides the size of Forge.
     * Forge already created the window with its size, so Drippy's size gets applied by resizing the window.
     */
    private void applyWindowSize() {
        int widthOverride = this.options.windowWidthOverride();
        int heightOverride = this.options.windowHeightOverride();
        this.baseWindowWidth = (widthOverride > 0) ? widthOverride : Math.max(1, FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH));
        this.baseWindowHeight = (heightOverride > 0) ? heightOverride : Math.max(1, FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT));
        EarlyWindowReferenceSizeStore.persist(this.drippyConfigDirectory, this.baseWindowWidth, this.baseWindowHeight);
        boolean maximized = GLFW.glfwGetWindowAttrib(this.window, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
        if ((widthOverride > 0 || heightOverride > 0) && !maximized) {
            updateWindowBounds();
            int width = (widthOverride > 0) ? widthOverride : this.windowWidth;
            int height = (heightOverride > 0) ? heightOverride : this.windowHeight;
            GLFW.glfwSetWindowSize(this.window, width, height);
            centerWindow(width, height);
        }
    }

    private void centerWindow(int width, int height) {
        long primaryMonitor = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode videoMode = primaryMonitor != 0L ? GLFW.glfwGetVideoMode(primaryMonitor) : null;
        if (videoMode != null) {
            GLFW.glfwSetWindowPos(this.window, Math.max(0, videoMode.width() - width) / 2, Math.max(0, videoMode.height() - height) / 2);
        }
    }

    private void updateFramebufferFromWindow() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var fbw = stack.mallocInt(1);
            var fbh = stack.mallocInt(1);
            GLFW.glfwGetFramebufferSize(this.window, fbw, fbh);
            this.framebufferWidth = Math.max(1, fbw.get(0));
            this.framebufferHeight = Math.max(1, fbh.get(0));
        }
    }

    private void updateWindowBounds() {
        if (this.window == 0L) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            var x = stack.mallocInt(1);
            var y = stack.mallocInt(1);
            GLFW.glfwGetWindowSize(this.window, width, height);
            GLFW.glfwGetWindowPos(this.window, x, y);
            this.windowWidth = Math.max(1, width.get(0));
            this.windowHeight = Math.max(1, height.get(0));
            this.windowX = x.get(0);
            this.windowY = y.get(0);
        }
    }

    /**
     * If Minecraft's "Monochrome Logo" setting is on, which makes the loading screen black instead of red.
     */
    private boolean isDarkMojangBackground() {
        if (System.getenv("FML_EARLY_WINDOW_DARK") != null) {
            return true;
        }
        for (String line : readMinecraftOptions()) {
            int separator = line.indexOf(':');
            if (separator > 0 && "darkMojangStudiosBackground".equals(line.substring(0, separator).trim())) {
                return Boolean.parseBoolean(line.substring(separator + 1).trim());
            }
        }
        return false;
    }

    /**
     * Reads the lines of Minecraft's options file, or returns no lines if it doesn't exist yet.
     */
    private List<String> readMinecraftOptions() {
        if (this.gameDirectory == null) {
            return List.of();
        }
        Path optionsFile = this.gameDirectory.resolve("options.txt");
        if (!Files.isRegularFile(optionsFile)) {
            return List.of();
        }
        try {
            return Files.readAllLines(optionsFile, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read Minecraft options from {}", optionsFile, exception);
            return List.of();
        }
    }

    private void startRenderThread() {
        this.renderThread = new Thread(this::renderLoop, "Drippy-EarlyWindow");
        this.renderThread.setDaemon(true);
        this.renderThread.start();
    }

    /**
     * Stops the render thread and waits until it released the GL context of the window, so the calling thread can take the context over.
     * The render thread only checks {@link #running} between frames, so it can need a while to stop, for example when it still loads big textures.
     * Taking the context over while the render thread still has it makes every GL call of the new owner fail, so this waits as long as NeoForge's
     * early window does and shows an error instead of crashing if the render thread is stuck.
     */
    private void stopRenderThread() {
        this.running = false;
        this.ticker = EMPTY_TICK;
        Thread thread = this.renderThread;
        if (thread == null) {
            return;
        }
        try {
            thread.join(RENDER_THREAD_STOP_TIMEOUT_MILLIS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) {
            showError("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
            System.exit(1);
        }
    }

    private void renderLoop() {
        // Everything has to run inside the try block, so the GL context always gets released, even if something fails. Otherwise, stopRenderThread() can't hand it over.
        try {
            GLFW.glfwMakeContextCurrent(this.window);
            this.renderCapabilities = GL.createCapabilities();
            GL.setCapabilities(this.renderCapabilities);
            this.coreRenderer = new EarlyWindowCoreRenderer();
            this.canvas = new EarlyWindowCanvas(this.coreRenderer);
            this.frameCapture = EarlyWindowFrameCapture.createIfRequested();
            GLFW.glfwSwapInterval(1);
            loadTextures();
            this.lastProgressSampleNanos = System.nanoTime();

            while (this.running && !GLFW.glfwWindowShouldClose(this.window)) {
                GL.setCapabilities(this.renderCapabilities);
                drawFrame();
                GLFW.glfwSwapBuffers(this.window);
            }
        } finally {
            cleanupRenderer();
            cleanupTextures();
            GL.setCapabilities(null);
            GLFW.glfwMakeContextCurrent(0L);
        }
    }

    @Override
    public void updateFramebufferSize(IntConsumer width, IntConsumer height) {
        width.accept(this.framebufferWidth);
        height.accept(this.framebufferHeight);
    }

    @Override
    public long setupMinecraftWindow(IntSupplier width, IntSupplier height, Supplier<String> title, LongSupplier monitor) {
        stopRenderThread();

        GLFW.glfwMakeContextCurrent(this.window);
        GL.createCapabilities();
        GLFW.glfwSetWindowTitle(this.window, title.get());
        GLFW.glfwSwapInterval(0);
        GLFW.glfwSetFramebufferSizeCallback(this.window, null);
        GLFW.glfwSetWindowSizeCallback(this.window, null);
        GLFW.glfwSetWindowPosCallback(this.window, null);
        GLFW.glfwMakeContextCurrent(0L);
        return this.window;
    }

    @Override
    public boolean positionWindow(Optional<Object> monitor, IntConsumer widthSetter, IntConsumer heightSetter, IntConsumer xSetter, IntConsumer ySetter) {
        widthSetter.accept(this.windowWidth);
        heightSetter.accept(this.windowHeight);
        xSetter.accept(this.windowX);
        ySetter.accept(this.windowY);
        return true;
    }

    /**
     * Forge's loading overlay continues the loading screen once Minecraft took the window over. Drippy's mod renders its own loading screen in it.
     */
    @Override
    public <T> Supplier<T> loadingOverlay(Supplier<?> mc, Supplier<?> ri, Consumer<Optional<Throwable>> ex, boolean fade) {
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

    /**
     * The window still has the GL context Forge's early window created for it.
     */
    @Override
    public String getGLVersion() {
        return this.forgeWindow.getGLVersion();
    }

    private void pollEvents() {
        if (this.window != 0L) {
            GLFW.glfwPollEvents();
        }
    }

    private void cleanupRenderer() {
        this.renderer.close();
        if (this.coreRenderer != null) {
            this.coreRenderer.close();
            this.coreRenderer = null;
        }
        if (this.frameCapture != null) {
            this.frameCapture.close();
            this.frameCapture = null;
        }
    }

    private void showError(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", true);
    }

    private void drawFrame() {
        processPendingWebTextures();
        long now = System.nanoTime();
        updateProgress(now);
        boolean capturing = this.frameCapture != null && this.frameCapture.beginCaptureIfDue(this.framebufferWidth, this.framebufferHeight, now);

        GL11.glViewport(0, 0, this.framebufferWidth, this.framebufferHeight);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glClearColor(EarlyLoadingColors.red(this.backgroundColor), EarlyLoadingColors.green(this.backgroundColor), EarlyLoadingColors.blue(this.backgroundColor), 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        this.coreRenderer.beginFrame(this.windowWidth, this.windowHeight);
        this.canvas.setFrameNanos(now);
        Viewport viewport = new Viewport(this.windowWidth, this.windowHeight, this.framebufferWidth, this.framebufferHeight, this.baseWindowWidth, this.baseWindowHeight);
        this.renderer.render(this.canvas, new EarlyLoadingRenderer.Frame<>(this.options, viewport, this.textures, this.backgroundColor, this.progress, collectLoggerMessages(now), false, now));
        this.coreRenderer.endFrame();
        GL11.glDisable(GL11.GL_BLEND);
        if (capturing) {
            this.frameCapture.finishCapture();
        }
    }

    /**
     * Updates the progress bar with the progress of the first progress meter of the mod loader that has steps.
     */
    private void updateProgress(long now) {
        float deltaSeconds = (now - this.lastProgressSampleNanos) / 1_000_000_000f;
        this.lastProgressSampleNanos = now;
        float currentProgress = -1.0f;
        for (ProgressMeter meter : StartupNotificationManager.getCurrentProgress()) {
            if (meter.steps() > 0) {
                currentProgress = Math.max(0.0f, Math.min(1.0f, meter.progress()));
                break;
            }
        }
        this.progress.update(currentProgress, deltaSeconds);
    }

    /**
     * Collects the latest messages of the mod loader for the logger overlay, the newest first.
     */
    private List<LoggerMessage> collectLoggerMessages(long now) {
        this.loggerMessages.clear();
        for (StartupNotificationManager.AgeMessage message : StartupNotificationManager.getMessages()) {
            this.loggerMessages.add(new LoggerMessage(message.message().getText(), message.age()));
        }
        if (LOGGER_DEBUG_MODE) {
            injectDebugLoggerMessage(now);
            for (int i = this.loggerDebugMessages.size() - 1; i >= 0; i--) {
                DebugLoggerMessage message = this.loggerDebugMessages.get(i);
                this.loggerMessages.add(new LoggerMessage(message.text(), (int) ((now - message.createdAtNanos()) / 1_000_000L)));
            }
        }
        return this.loggerMessages;
    }

    private void injectDebugLoggerMessage(long now) {
        if ((now - this.lastDebugMessageNanos) < LOGGER_DEBUG_MESSAGE_INTERVAL_NANOS) {
            return;
        }
        this.lastDebugMessageNanos = now;
        String message = LOGGER_DEBUG_MESSAGE_POOL[ThreadLocalRandom.current().nextInt(LOGGER_DEBUG_MESSAGE_POOL.length)];
        this.loggerDebugMessages.add(new DebugLoggerMessage(message, now));
        if (this.loggerDebugMessages.size() > LOGGER_DEBUG_MAX_MESSAGES) {
            this.loggerDebugMessages.remove(0);
        }
    }

    private void loadTextures() {
        TexturePathOrigin logoOrigin = loadConfiguredTexture(this.options.logo().texturePath(), texture -> this.textures.setLogo(texture, false), "logo texture");
        if (this.textures.logo() == null && logoOrigin != TexturePathOrigin.REMOTE) {
            this.textures.setLogo(this.textureLoader.loadBundledTexture(MOJANG_LOGO_PATH), true);
        }
        loadConfiguredTexture(this.options.backgroundTexturePath(), this.textures::setBackground, "background texture");
        loadConfiguredTexture(this.options.bar().backgroundTexturePath(), this.textures::setBarBackground, "bar background texture");
        loadConfiguredTexture(this.options.bar().progressTexturePath(), this.textures::setBarProgress, "bar progress texture");
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            loadConfiguredTexture(this.options.watermark(corner).texturePath(), texture -> this.textures.setWatermark(corner, texture), corner.optionKey() + " watermark texture");
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingOptions.UsageIndicatorOptions indicator = this.options.usageIndicator(type);
            if (indicator.hidden()) {
                continue;
            }
            String label = type.optionKey() + " indicator";
            loadConfiguredTexture(indicator.backgroundTexturePath(), texture -> this.textures.setUsageIndicatorBackground(type, texture), label + " background texture");
            loadConfiguredTexture(indicator.fillTexturePath(), texture -> this.textures.setUsageIndicatorFill(type, texture), label + " fill texture");
        }
    }

    private TexturePathOrigin loadConfiguredTexture(String configuredPath, Consumer<LoadedTexture> setter, String label) {
        if (configuredPath == null || configuredPath.isBlank()) {
            setter.accept(null);
            return TexturePathOrigin.NONE;
        }
        if (isWebSource(configuredPath)) {
            setter.accept(null);
            enqueueWebTexture(configuredPath, setter, label);
            return TexturePathOrigin.REMOTE;
        }
        setter.accept(this.textureLoader.loadUserTexture(configuredPath, true));
        return TexturePathOrigin.LOCAL;
    }

    private void cleanupTextures() {
        deleteTexture(this.textures.background());
        deleteTexture(this.textures.logo());
        deleteTexture(this.textures.barBackground());
        deleteTexture(this.textures.barProgress());
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            deleteTexture(this.textures.watermark(corner));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            deleteTexture(this.textures.usageIndicatorBackground(type));
            deleteTexture(this.textures.usageIndicatorFill(type));
        }
        this.pendingWebTextures.clear();
    }

    private void deleteTexture(LoadedTexture texture) {
        if (texture != null) {
            texture.delete();
        }
    }

    private void enqueueWebTexture(String source, Consumer<LoadedTexture> setter, String label) {
        URI uri;
        try {
            uri = URI.create(source.trim());
        } catch (IllegalArgumentException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Ignoring invalid URL '{}' for {}", source, label);
            LOGGER.debug("[DRIPPY LOADING SCREEN] Detailed invalid URL reason for {}", label, ex);
            return;
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(WEB_TEXTURE_TIMEOUT)
                .header("Accept", "image/apng,image/png,image/jpeg,image/gif,image/*;q=0.8,*/*;q=0.5")
                .GET()
                .build();
        httpClient().sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                .whenComplete((response, throwable) -> {
                    if (throwable != null) {
                        LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to fetch web texture {} from {}", label, source);
                        LOGGER.debug("[DRIPPY LOADING SCREEN] Detailed fetch failure for {}", label, throwable);
                        return;
                    }
                    if (response == null) {
                        LOGGER.warn("[DRIPPY LOADING SCREEN] Missing response while fetching web texture {} from {}", label, source);
                        return;
                    }
                    int status = response.statusCode();
                    if (status < 200 || status >= 300) {
                        LOGGER.warn("[DRIPPY LOADING SCREEN] Web texture {} returned HTTP {} from {}", label, status, source);
                        return;
                    }
                    byte[] body = response.body();
                    if (body == null || body.length == 0) {
                        LOGGER.warn("[DRIPPY LOADING SCREEN] Web texture {} from {} returned empty body", label, source);
                        return;
                    }
                    this.pendingWebTextures.add(new PendingTextureUpload(body, setter, label));
                });
    }

    private HttpClient httpClient() {
        if (this.httpClient == null) {
            this.httpClient = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(WEB_TEXTURE_TIMEOUT)
                    .build();
        }
        return this.httpClient;
    }

    private boolean isWebSource(String configuredPath) {
        if (configuredPath == null) {
            return false;
        }
        String trimmed = configuredPath.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private void processPendingWebTextures() {
        if (this.pendingWebTextures.isEmpty()) {
            return;
        }
        PendingTextureUpload pending;
        while ((pending = this.pendingWebTextures.poll()) != null) {
            try {
                LoadedTexture texture = this.textureLoader.loadTextureFromBytes(pending.data(), true, pending.label());
                if (texture != null) {
                    pending.setter().accept(texture);
                }
            } catch (Exception ex) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to create web texture {}", pending.label());
                LOGGER.debug("[DRIPPY LOADING SCREEN] Detailed web texture failure for {}", pending.label(), ex);
            }
        }
    }

    private record PendingTextureUpload(byte[] data, Consumer<LoadedTexture> setter, String label) {}

    private record DebugLoggerMessage(String text, long createdAtNanos) {}

    private enum TexturePathOrigin {
        NONE,
        LOCAL,
        REMOTE
    }

}
