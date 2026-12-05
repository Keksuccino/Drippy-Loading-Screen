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
import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyWindowLaunchSize;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowFrameCapture;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import java.io.IOException;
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
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.earlydisplay.error.ErrorDisplay;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

public class DrippyEarlyWindowProvider implements ImmediateWindowProvider {

    public static final String PROVIDER_NAME = "drippy_early_window";
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Runnable EMPTY_TICK = () -> {};
    private static final String MOJANG_LOGO_PATH = "assets/minecraft/textures/gui/title/mojangstudios.png";
    private static final boolean LOGGER_DEBUG_MODE = false;
    private static final int LOGGER_DEBUG_MAX_MESSAGES = 12;
    private static final long LOGGER_DEBUG_MESSAGE_INTERVAL_NANOS = 2_000_000_000L;
    private static final String[] LOGGER_DEBUG_MESSAGE_POOL = {
            "Initializing Drippy Early Window renderer...",
            "Connecting to NeoForge loading pipeline",
            "Registering FancyMenu compatibility hooks",
            "Preparing APNG decoder",
            "Waiting for Minecraft bootstrap",
            "Completing early window handoff"
    };
    private static final Duration WEB_TEXTURE_TIMEOUT = Duration.ofSeconds(20);
    private static final long RENDER_THREAD_STOP_TIMEOUT_MILLIS = 30_000L;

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
    private String effectiveWindowTitle = "Minecraft";
    private String assetsDirectory;
    private String assetIndex;
    private String minecraftVersion = "";
    private String neoForgeVersion = "";
    private String lastProgressLabel = "";
    private boolean vulkanBackendRequested;

    private final EarlyLoadingTextures<LoadedTexture> textures = new EarlyLoadingTextures<>();
    private final EarlyLoadingRenderer<LoadedTexture> renderer = new EarlyLoadingRenderer<>();
    private final EarlyLoadingProgress progress = new EarlyLoadingProgress();
    private final List<LoggerMessage> loggerMessages = new ArrayList<>();
    private final List<DebugLoggerMessage> loggerDebugMessages = new ArrayList<>();
    private long lastDebugMessageNanos;
    private long lastProgressSampleNanos;

    @Override
    public String name() {
        return PROVIDER_NAME;
    }

    @Override
    public void initialize(ProgramArgs arguments) {
        EarlyWindowOffscreenMode.detect();
        this.gameDirectory = FMLPaths.GAMEDIR.get();
        this.textureLoader = new EarlyWindowTextureLoader(this.gameDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        Path configDir = FMLPaths.CONFIGDIR.get();
        this.drippyConfigDirectory = configDir.resolve("drippyloadingscreen");
        this.options = EarlyLoadingOptionsParser.load(configDir);
        this.effectiveWindowTitle = this.options.windowTitle();
        this.backgroundColor = this.options.backgroundColor(isDarkMojangBackground());
        this.assetsDirectory = arguments.get("assetsDir");
        this.assetIndex = arguments.get("assetIndex");
        this.vulkanBackendRequested = isVulkanBackendRequested(arguments);

        setupWindow(arguments.getArguments());
        startRenderThread();
        this.ticker = this::pollEvents;
    }

    @Override
    public void setMinecraftVersion(String version) {
        this.minecraftVersion = version == null ? "" : version;
    }

    @Override
    public void setNeoForgeVersion(String version) {
        if (version == null || Objects.equals(this.neoForgeVersion, version)) {
            return;
        }
        this.neoForgeVersion = version;
        StartupNotificationManager.modLoaderConsumer().ifPresent(consumer -> consumer.accept("Starting NeoForge " + version));
    }

    private void setupWindow(String[] arguments) {
        GLFWErrorCallback.createPrint(System.err).set();
        EarlyWindowOffscreenMode.prepareBackendInit();
        if (!GLFW.glfwInit()) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to initialize GLFW for Drippy early window!");
        }

        int configuredWidth = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH);
        int configuredHeight = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT);
        boolean configuredMaximized = FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_MAXIMIZED);
        EarlyWindowLaunchSize launchSize = EarlyWindowLaunchSize.resolve(arguments, configuredWidth, configuredHeight, configuredMaximized, this.options.windowWidthOverride(), this.options.windowHeightOverride());
        this.windowWidth = launchSize.width();
        this.windowHeight = launchSize.height();
        this.baseWindowWidth = launchSize.referenceWidth();
        this.baseWindowHeight = launchSize.referenceHeight();
        EarlyWindowReferenceSizeStore.persist(this.drippyConfigDirectory, this.baseWindowWidth, this.baseWindowHeight);

        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_NATIVE_CONTEXT_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_TRUE);
        EarlyWindowOffscreenMode.prepareWindowCreation();
        if (FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.DEBUG_OPENGL)) {
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_DEBUG_CONTEXT, GLFW.GLFW_TRUE);
        }

        this.window = GLFW.glfwCreateWindow(this.windowWidth, this.windowHeight, this.effectiveWindowTitle, 0L, 0L);
        if (this.window == 0L) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create Drippy early window! " + readLastGlfwError());
        }

        centerWindow();
        // Off-screen test clients stay windowed, because maximizing can show the window
        if (launchSize.maximized() && !EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwMaximizeWindow(this.window);
            updateWindowBounds();
        }
        GLFW.glfwMakeContextCurrent(this.window);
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

        if (!EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwShowWindow(this.window);
        }
        GLFW.glfwMakeContextCurrent(0L);
        this.running = true;
    }

    private void centerWindow() {
        long primaryMonitor = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode videoMode = primaryMonitor != 0L ? GLFW.glfwGetVideoMode(primaryMonitor) : null;
        if (videoMode != null) {
            int x = Math.max(0, videoMode.width() - this.windowWidth) / 2;
            int y = Math.max(0, videoMode.height() - this.windowHeight) / 2;
            GLFW.glfwSetWindowPos(this.window, x, y);
            this.windowX = x;
            this.windowY = y;
        } else {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var posX = stack.mallocInt(1);
                var posY = stack.mallocInt(1);
                GLFW.glfwGetWindowPos(this.window, posX, posY);
                this.windowX = posX.get(0);
                this.windowY = posY.get(0);
            }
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

    private static String readLastGlfwError() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var descriptionPointer = stack.mallocPointer(1);
            int error = GLFW.glfwGetError(descriptionPointer);
            if (error == GLFW.GLFW_NO_ERROR) {
                return "";
            }
            long descriptionAddress = descriptionPointer.get(0);
            String description = descriptionAddress == 0L ? "" : MemoryUtil.memUTF8(descriptionAddress);
            return String.format(Locale.ROOT, "GLFW error [0x%X] %s", error, description);
        }
    }

    private boolean isVulkanBackendRequested(ProgramArgs arguments) {
        String forcedBackend = normalizeOptionValue(arguments.get("graphicsBackend"));
        if (!forcedBackend.isEmpty()) {
            return "vulkan".equals(forcedBackend);
        }
        String preferredBackend = "";
        boolean startedCleanly = true;
        for (String rawLine : readMinecraftOptions()) {
            int separator = rawLine.indexOf(':');
            if (separator <= 0) {
                continue;
            }
            String key = rawLine.substring(0, separator).trim();
            String value = normalizeOptionValue(rawLine.substring(separator + 1));
            if ("preferredGraphicsBackend".equals(key)) {
                preferredBackend = value;
            } else if ("startedCleanly".equals(key)) {
                startedCleanly = Boolean.parseBoolean(value);
            }
        }
        return startedCleanly && "vulkan".equals(preferredBackend);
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

    private static String normalizeOptionValue(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value.toLowerCase(Locale.ROOT);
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
     * own early window does and shows an error instead of crashing if the render thread is stuck.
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
            crash("The early loading screen seems stuck and can't hand the game window over to Minecraft.");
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
    public long takeOverGlfwWindow() {
        return takeOverGlfwWindow(true);
    }

    private long takeOverGlfwWindow(boolean allowVulkanReplacement) {
        stopRenderThread();

        updateWindowBounds();
        clearWindowCallbacks(this.window);
        if (allowVulkanReplacement && this.vulkanBackendRequested) {
            completeProgress();
            return replaceWithVulkanWindow();
        }

        GLFW.glfwMakeContextCurrent(this.window);
        GLFW.glfwSwapInterval(0);
        completeProgress();
        return this.window;
    }

    private long replaceWithVulkanWindow() {
        long oldWindow = this.window;
        GLFW.glfwMakeContextCurrent(0L);
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_TRUE);
        EarlyWindowOffscreenMode.prepareWindowCreation();

        long replacementWindow = GLFW.glfwCreateWindow(this.windowWidth, this.windowHeight, this.effectiveWindowTitle, 0L, 0L);
        if (replacementWindow == 0L) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create Vulkan handoff window! " + readLastGlfwError());
        }

        GLFW.glfwSetWindowPos(replacementWindow, this.windowX, this.windowY);
        boolean maximized = oldWindow != 0L && GLFW.glfwGetWindowAttrib(oldWindow, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
        if (oldWindow != 0L) {
            GLFW.glfwDestroyWindow(oldWindow);
        }
        // Off-screen test clients keep the handoff window hidden and windowed
        if (!EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwShowWindow(replacementWindow);
        }
        if (maximized && !EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwMaximizeWindow(replacementWindow);
        }
        this.window = replacementWindow;
        return replacementWindow;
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
        StartupNotificationManager.modLoaderConsumer().ifPresent(consumer -> consumer.accept(sanitized));
    }

    @Override
    public void completeProgress() {
        this.lastProgressLabel = "";
        this.progress.complete();
    }

    private void pollEvents() {
        if (this.window != 0L) {
            GLFW.glfwPollEvents();
        }
    }

    private static void clearWindowCallbacks(long window) {
        if (window != 0L) {
            Callbacks.glfwFreeCallbacks(window);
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

    @Override
    public void crash(String message) {
        LOGGER.error("Early window crash: {}", message);
        // The dialog would show up on screen
        if (EarlyWindowOffscreenMode.isEnabled()) return;
        TinyFileDialogs.tinyfd_messageBox("Drippy Loading Screen", message, "ok", "error", 1);
    }

    @Override
    public void displayFatalErrorAndExit(List<ModLoadingIssue> issues, Path modsFolder, Path logFile, Path crashReportFile) {
        long windowHandle = this.takeOverGlfwWindow(false);
        GL.createCapabilities();
        this.running = false;
        ErrorDisplay.fatal(windowHandle, this.assetsDirectory, this.assetIndex, issues, modsFolder, logFile, crashReportFile);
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
        if (this.textureLoader == null) {
            this.textureLoader = new EarlyWindowTextureLoader(this.gameDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
        }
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
        if (this.textureLoader == null) {
            this.textureLoader = new EarlyWindowTextureLoader(this.gameDirectory, DrippyEarlyWindowProvider.class.getClassLoader());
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
