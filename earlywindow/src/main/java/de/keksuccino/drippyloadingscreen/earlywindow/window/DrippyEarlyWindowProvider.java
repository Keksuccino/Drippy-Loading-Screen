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
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.earlydisplay.error.ErrorDisplay;
import net.neoforged.fml.earlydisplay.render.backend.ELSRenderBackend;
import net.neoforged.fml.earlydisplay.render.backend.opengl.GlRenderer;
import net.neoforged.fml.loading.EarlyLoadingScreenController.WindowState;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLMessageBox;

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
    private static final long RENDER_THREAD_STOP_POLL_MILLIS = 10L;

    private EarlyWindowSdlWindow window;
    private volatile boolean running;
    private int baseWindowWidth = 1;
    private int baseWindowHeight = 1;
    private Runnable ticker = EMPTY_TICK;
    private Supplier<Object> handoverRenderBackend;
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

        setupWindow(arguments.getArguments());
        startRenderThread();
        this.ticker = this.window::pollEvents;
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
        int configuredWidth = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_WIDTH);
        int configuredHeight = FMLConfig.getIntConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_HEIGHT);
        boolean configuredMaximized = FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_MAXIMIZED);
        EarlyWindowLaunchSize launchSize = EarlyWindowLaunchSize.resolve(arguments, configuredWidth, configuredHeight, configuredMaximized, this.options.windowWidthOverride(), this.options.windowHeightOverride());
        this.baseWindowWidth = launchSize.referenceWidth();
        this.baseWindowHeight = launchSize.referenceHeight();
        EarlyWindowReferenceSizeStore.persist(this.drippyConfigDirectory, this.baseWindowWidth, this.baseWindowHeight);

        // Off-screen test clients stay windowed, like the game window in that mode
        boolean maximized = launchSize.maximized() && !EarlyWindowOffscreenMode.isEnabled();
        this.window = EarlyWindowSdlWindow.create(this.effectiveWindowTitle, launchSize.width(), launchSize.height(), maximized);
        this.running = true;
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
     * Stops the render thread and waits until it released the GL context of the window, so the window and its context can get destroyed or taken over.
     * The render thread only checks {@link #running} between frames, so it can need a while to stop, for example when it still loads big textures.
     * On macOS, it can also wait for the main thread to update the context, so this lets SDL process its main thread work while it waits
     * (see {@link EarlyWindowSdlWindow#pumpEvents()}). Destroying the context while the render thread still has it makes the game crash,
     * so this waits as long as NeoForge's own early window does and shows an error instead if the render thread is stuck.
     */
    private void stopRenderThread() {
        this.running = false;
        this.ticker = EMPTY_TICK;
        Thread thread = this.renderThread;
        if (thread == null) {
            return;
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RENDER_THREAD_STOP_TIMEOUT_MILLIS);
        try {
            thread.join(RENDER_THREAD_STOP_POLL_MILLIS);
            while (thread.isAlive() && System.nanoTime() < deadline) {
                this.window.pumpEvents();
                thread.join(RENDER_THREAD_STOP_POLL_MILLIS);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) {
            crash("The early loading screen seems stuck and can't hand over to Minecraft.");
            System.exit(1);
        }
    }

    private void renderLoop() {
        // Everything has to run inside the try block, so the GL context always gets released, even if something fails. Otherwise, the main thread can't destroy it.
        try {
            this.window.makeContextCurrent();
            this.renderCapabilities = GL.createCapabilities();
            GL.setCapabilities(this.renderCapabilities);
            LOGGER.info("[DRIPPY LOADING SCREEN] Early window GL info: {} GL version {}, {}", GL11.glGetString(GL11.GL_RENDERER), GL11.glGetString(GL11.GL_VERSION), GL11.glGetString(GL11.GL_VENDOR));
            this.coreRenderer = new EarlyWindowCoreRenderer();
            this.canvas = new EarlyWindowCanvas(this.coreRenderer);
            this.frameCapture = EarlyWindowFrameCapture.createIfRequested();
            loadTextures();
            this.lastProgressSampleNanos = System.nanoTime();

            while (this.running) {
                GL.setCapabilities(this.renderCapabilities);
                drawFrame();
                this.window.swapBuffers();
            }
        } finally {
            cleanupRenderer();
            cleanupTextures();
            GL.setCapabilities(null);
            this.window.releaseContext();
        }
    }

    @Override
    public void stopEventPolling() {
        if (this.window != null) {
            this.window.stopEventPolling();
        }
    }

    /**
     * Stops the early loading screen and destroys its window, because Minecraft has its own window.
     * The early loading screen doesn't render on Minecraft's window, so its render backend only gets used for the fatal error screen.
     */
    @Override
    public WindowState handOverToMinecraft(Supplier<Object> renderBackend) {
        stopRenderThread();
        completeProgress();
        this.handoverRenderBackend = renderBackend;
        WindowState state = this.window.captureState();
        this.window.destroy();
        this.window = null;
        return state;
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
        if (!SDLMessageBox.SDL_ShowSimpleMessageBox(SDLMessageBox.SDL_MESSAGEBOX_ERROR, "Drippy Loading Screen", message, 0L)) {
            LOGGER.error("[DRIPPY LOADING SCREEN] Failed to show the early window crash dialog: {}", SDLError.SDL_GetError());
        }
    }

    /**
     * Shows NeoForge's fatal error screen and exits the game. Before the handover, the error screen takes the early window over with
     * NeoForge's own OpenGL backend, which needs its own context. After the handover, it renders on Minecraft's window with the render backend
     * Minecraft handed over, like NeoForge's own early window does.
     */
    @Override
    public void displayFatalErrorAndExit(List<ModLoadingIssue> issues, Path modsFolder, Path logFile, Path crashReportFile) {
        ELSRenderBackend backend;
        if (this.window != null) {
            stopRenderThread();
            this.window.destroyGlContext();
            backend = GlRenderer.setupBackend(this.window.handle());
        } else {
            backend = (ELSRenderBackend) this.handoverRenderBackend.get();
        }
        ErrorDisplay.fatal(backend, this.assetsDirectory, this.assetIndex, issues, modsFolder, logFile, crashReportFile);
    }

    private void drawFrame() {
        processPendingWebTextures();
        long now = System.nanoTime();
        updateProgress(now);
        int windowWidth = this.window.width();
        int windowHeight = this.window.height();
        int framebufferWidth = this.window.framebufferWidth();
        int framebufferHeight = this.window.framebufferHeight();
        boolean capturing = this.frameCapture != null && this.frameCapture.beginCaptureIfDue(framebufferWidth, framebufferHeight, now);

        GL11.glViewport(0, 0, framebufferWidth, framebufferHeight);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glClearColor(EarlyLoadingColors.red(this.backgroundColor), EarlyLoadingColors.green(this.backgroundColor), EarlyLoadingColors.blue(this.backgroundColor), 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        this.coreRenderer.beginFrame(windowWidth, windowHeight);
        this.canvas.setFrameNanos(now);
        Viewport viewport = new Viewport(windowWidth, windowHeight, framebufferWidth, framebufferHeight, this.baseWindowWidth, this.baseWindowHeight);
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
