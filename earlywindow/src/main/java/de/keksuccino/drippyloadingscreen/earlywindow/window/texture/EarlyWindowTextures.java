package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingTextures;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;
import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.LoadedTexture;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Loads the textures of the early window without blocking its drawing: images get decoded on a background worker and only get uploaded on the
 * thread that draws the early window, at the start of a frame, so the window shows its first frames right away.<br>
 * Web images show their cached copy of the last launch right away (see {@link WebTextureCache}), while their download refreshes the cache for the next
 * launch. The shown image never changes while the window is open.<br>
 * If the logo has no image of its own or its image fails to load, the window shows Minecraft's Mojang Studios logo instead.
 */
public final class EarlyWindowTextures implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String MOJANG_LOGO_PATH = "assets/minecraft/textures/gui/title/mojangstudios.png";
    private static final String WEB_CACHE_DIRECTORY = "early_loading_cache";

    private final EarlyWindowTextureLoader loader;
    private final WebTextureCache webCache;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(EarlyWindowTextures::createWorkerThread);
    private final Queue<PendingUpload> pendingUploads = new ConcurrentLinkedQueue<>();
    private final EarlyLoadingTextures<LoadedTexture> textures = new EarlyLoadingTextures<>();
    private final List<LoadedTexture> uploadedTextures = new ArrayList<>();
    private volatile boolean closed;
    private boolean loading;

    /**
     * @param drippyConfigDirectory Drippy's config directory, {@code <config directory>/drippyloadingscreen}, which holds the cache of web images.
     * @param resourceLoader The class loader to search for bundled textures first, see {@link EarlyWindowTextureLoader}.
     */
    public EarlyWindowTextures(Path gameDirectory, Path drippyConfigDirectory, ClassLoader resourceLoader) {
        this.loader = new EarlyWindowTextureLoader(gameDirectory, resourceLoader);
        this.webCache = new WebTextureCache(drippyConfigDirectory.resolve(WEB_CACHE_DIRECTORY), WebTextureCache.MAX_DOWNLOAD_BYTES);
    }

    private static Thread createWorkerThread(Runnable runnable) {
        Thread thread = new Thread(runnable, "Drippy-EarlyWindow-Textures");
        thread.setDaemon(true);
        return thread;
    }

    /**
     * Starts loading all textures of the options in the background and returns right away. Loaded textures show up in {@link #textures()} once
     * {@link #processUploads()} uploaded them. Works on any thread, but only once.
     */
    public void load(EarlyLoadingOptions options) {
        if (this.loading) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] The early window textures are loading already!");
        }
        this.loading = true;
        EarlyLoadingOptions.ImageOptions logo = options.logo();
        EarlyLoadingOptions.BarOptions bar = options.bar();
        List<TextureRequest> requests = new ArrayList<>();
        requests.add(new TextureRequest(logo.texturePath(), logo.hidden(), texture -> this.textures.setLogo(texture, false), "logo texture", true));
        requests.add(new TextureRequest(options.backgroundTexturePath(), false, this.textures::setBackground, "background texture", false));
        requests.add(new TextureRequest(bar.backgroundTexturePath(), bar.hidden(), this.textures::setBarBackground, "bar background texture", false));
        requests.add(new TextureRequest(bar.progressTexturePath(), bar.hidden(), this.textures::setBarProgress, "bar progress texture", false));
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            requests.add(new TextureRequest(options.watermark(corner).texturePath(), false, texture -> this.textures.setWatermark(corner, texture), corner.optionKey() + " watermark texture", false));
        }
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            EarlyLoadingOptions.UsageIndicatorOptions indicator = options.usageIndicator(type);
            String label = type.optionKey() + " indicator";
            requests.add(new TextureRequest(indicator.backgroundTexturePath(), indicator.hidden(), texture -> this.textures.setUsageIndicatorBackground(type, texture), label + " background texture", false));
            requests.add(new TextureRequest(indicator.fillTexturePath(), indicator.hidden(), texture -> this.textures.setUsageIndicatorFill(type, texture), label + " fill texture", false));
        }

        // Hidden elements keep their cached web image, so it is still there once they get shown again
        Set<String> webSources = new HashSet<>();
        for (TextureRequest request : requests) {
            if (request.path() != null && WebTextureCache.isWebSource(request.path())) {
                webSources.add(request.path());
            }
        }
        // The cleanup runs before the first download starts, so it can't delete the temporary file of a running download
        submit("web texture cache cleanup", () -> this.webCache.removeUnused(webSources));
        if (!logo.hidden() && logo.texturePath() == null) {
            submit("Mojang Studios logo", this::loadMojangLogo);
        }
        for (TextureRequest request : requests) {
            if (request.path() != null && !request.hidden()) {
                submit(request.label(), () -> loadRequest(request));
            }
        }
    }

    /**
     * Uploads all textures that finished decoding. Has to get called on the thread that draws the early window, once per frame before rendering.
     */
    public void processUploads(GpuTextureFactory factory) {
        PendingUpload upload;
        while ((upload = this.pendingUploads.poll()) != null) {
            try (DecodedTexture decoded = upload.decoded()) {
                LoadedTexture texture = this.loader.upload(decoded, upload.filter(), factory);
                this.uploadedTextures.add(texture);
                upload.target().accept(texture);
            }
        }
    }

    /**
     * Takes all uploaded textures off the GPU, because the graphics context they live in goes away. Has to get called on the thread that draws the
     * early window. See {@link LoadedTexture#moveOffGpu()}.
     */
    public void moveOffGpu() {
        for (LoadedTexture texture : this.uploadedTextures) {
            texture.moveOffGpu();
        }
    }

    /**
     * Puts all uploaded textures back on the GPU, after {@link #moveOffGpu()}. Has to get called on the thread that draws the early window, which can
     * be a different one than before.
     */
    public void moveToGpu(GpuTextureFactory factory) {
        for (LoadedTexture texture : this.uploadedTextures) {
            texture.moveToGpu(factory);
        }
    }

    /**
     * The loader the textures get decoded and uploaded with, also usable for other images of the early window.
     */
    public EarlyWindowTextureLoader loader() {
        return this.loader;
    }

    /**
     * The uploaded textures of the early window elements. Only for the thread that draws the early window.
     */
    public EarlyLoadingTextures<LoadedTexture> textures() {
        return this.textures;
    }

    /**
     * Stops loading and deletes all textures. Has to get called on the thread that draws the early window. Running web downloads still finish in the
     * background, so they can refresh the cache for the next launch.
     */
    @Override
    public void close() {
        synchronized (this.pendingUploads) {
            this.closed = true;
        }
        this.worker.shutdown();
        this.webCache.close();
        PendingUpload upload;
        while ((upload = this.pendingUploads.poll()) != null) {
            upload.decoded().close();
        }
        for (LoadedTexture texture : this.uploadedTextures) {
            texture.delete();
        }
        this.uploadedTextures.clear();
    }

    /**
     * Runs the job on the worker. Jobs that are still queued when the textures get closed do nothing.
     */
    private void submit(String label, Runnable job) {
        try {
            this.worker.execute(() -> {
                if (this.closed) {
                    return;
                }
                try {
                    job.run();
                } catch (RuntimeException ex) {
                    LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to load the early loading {}", label, ex);
                }
            });
        } catch (RejectedExecutionException ignored) {
            // The textures got closed, so nothing needs the result anymore
        }
    }

    private void loadRequest(TextureRequest request) {
        if (WebTextureCache.isWebSource(request.path())) {
            loadWebTexture(request);
            return;
        }
        DecodedTexture decoded = this.loader.decodeUserTexture(request.path());
        if (decoded != null) {
            queueUpload(decoded, Filter.NEAREST, request.target());
        } else if (request.logo()) {
            loadMojangLogo();
        }
    }

    private void loadWebTexture(TextureRequest request) {
        byte[] cached = this.webCache.readCached(request.path());
        // Downloads even when the cached copy shows, so the next launch shows the current image
        CompletableFuture<byte[]> download = this.webCache.download(request.path());
        if (cached != null && queueUserTexture(cached, request)) {
            return;
        }
        download.whenComplete((data, failure) -> submit(request.label(), () -> {
            if ((data == null || !queueUserTexture(data, request)) && request.logo()) {
                loadMojangLogo();
            }
        }));
    }

    private boolean queueUserTexture(byte[] data, TextureRequest request) {
        DecodedTexture decoded = this.loader.decodeUserTexture(data, request.path());
        if (decoded == null) {
            return false;
        }
        queueUpload(decoded, Filter.NEAREST, request.target());
        return true;
    }

    private void loadMojangLogo() {
        DecodedImage logo = this.loader.decodeBundled(MOJANG_LOGO_PATH);
        if (logo != null) {
            // Minecraft renders this logo smoothly scaled
            queueUpload(logo, Filter.LINEAR, texture -> this.textures.setLogo(texture, true));
        }
    }

    /**
     * Queues the decoded texture for the next {@link #processUploads()}, or frees it right away if the textures got closed in the meantime.
     */
    private void queueUpload(DecodedTexture decoded, Filter filter, Consumer<LoadedTexture> target) {
        synchronized (this.pendingUploads) {
            if (!this.closed) {
                this.pendingUploads.add(new PendingUpload(decoded, filter, target));
                return;
            }
        }
        decoded.close();
    }

    /**
     * @param path The configured texture path, or {@code null} if the element has no image.
     * @param target Gets the uploaded texture on the thread that draws the early window.
     * @param logo If the Mojang Studios logo replaces the texture if it fails to load.
     */
    private record TextureRequest(String path, boolean hidden, Consumer<LoadedTexture> target, String label, boolean logo) {
    }

    private record PendingUpload(DecodedTexture decoded, Filter filter, Consumer<LoadedTexture> target) {
    }

}
