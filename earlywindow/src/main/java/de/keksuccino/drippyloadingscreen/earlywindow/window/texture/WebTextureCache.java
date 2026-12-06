package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Downloads the web images of the early window and keeps the last downloaded copy of every image on disk, so the early window can show it right away
 * on the next launch. The early window is often open for only a few seconds, which is not enough to download big images.<br>
 * Cache files are named after the SHA-256 hash of their URL.
 */
final class WebTextureCache implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Bigger downloads get cancelled, so a wrong URL can't fill the memory or the disk. */
    static final int MAX_DOWNLOAD_BYTES = 64 * 1024 * 1024;
    private static final int UNKNOWN_LENGTH_BUFFER_BYTES = 64 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final String ACCEPT_HEADER = "image/apng,image/png,image/jpeg,image/gif,image/*;q=0.8,*/*;q=0.5";
    private static final String TEMP_FILE_SUFFIX = ".tmp";

    private final Path directory;
    private final int maxDownloadBytes;
    private HttpClient httpClient;
    private boolean closed;

    /**
     * @param maxDownloadBytes Bigger downloads get cancelled, normally {@link #MAX_DOWNLOAD_BYTES}.
     */
    WebTextureCache(Path directory, int maxDownloadBytes) {
        this.directory = directory;
        this.maxDownloadBytes = maxDownloadBytes;
    }

    /**
     * If the configured texture path is a web URL.
     */
    static boolean isWebSource(String path) {
        String lower = path.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    static String fileName(String url) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            // Every Java runtime has to support SHA-256
            throw new IllegalStateException(ex);
        }
    }

    /**
     * The cached copy of the image of the URL, or {@code null} if there is none.
     */
    byte[] readCached(String url) {
        Path file = this.directory.resolve(fileName(url));
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Files.readAllBytes(file);
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to read the cached early loading web texture {}", file, ex);
            return null;
        }
    }

    /**
     * Downloads the image of the URL in the background and stores it in the cache. Downloads that are running when the cache gets closed still finish.
     *
     * @return The downloaded data. Fails if the download fails, for example if the server answers with an error or with too much data.
     */
    CompletableFuture<byte[]> download(String url) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("Accept", ACCEPT_HEADER).GET().build();
        } catch (IllegalArgumentException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Invalid early loading texture URL '{}': {}", url, ex.getMessage());
            return CompletableFuture.failedFuture(ex);
        }
        HttpClient client = client();
        if (client == null) {
            return CompletableFuture.failedFuture(new IOException("The web texture cache got closed"));
        }
        return client.sendAsync(request, info -> new LimitedBodySubscriber(info, this.maxDownloadBytes))
                .thenApply(response -> {
                    store(url, response.body());
                    return response.body();
                })
                .whenComplete((data, failure) -> {
                    if (failure != null) {
                        Throwable cause = (failure instanceof CompletionException && failure.getCause() != null) ? failure.getCause() : failure;
                        LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to download the early loading web texture {}: {}", url, cause.toString());
                    }
                });
    }

    /**
     * Deletes all files of the cache that don't belong to one of the given URLs.
     */
    void removeUnused(Collection<String> usedUrls) {
        if (!Files.isDirectory(this.directory)) {
            return;
        }
        Set<String> usedFileNames = new HashSet<>();
        for (String url : usedUrls) {
            usedFileNames.add(fileName(url));
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.directory)) {
            for (Path file : files) {
                if (Files.isRegularFile(file) && !usedFileNames.contains(file.getFileName().toString())) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to clean up the early loading web texture cache {}", this.directory, ex);
        }
    }

    /**
     * Stops accepting new downloads. Running downloads still finish and update the cache, because a later launch needs them.
     */
    @Override
    public synchronized void close() {
        this.closed = true;
        // Java 17 can't shut an HTTP client down. Running downloads keep it alive until they are done, then it stops by itself, because nothing
        // references it anymore.
        this.httpClient = null;
    }

    /**
     * The HTTP client gets created on the first download, because creating it takes a while and most setups have no web images.
     *
     * @return The client, or {@code null} if the cache got closed.
     */
    private synchronized HttpClient client() {
        if (this.closed) {
            return null;
        }
        if (this.httpClient == null) {
            this.httpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(TIMEOUT).build();
        }
        return this.httpClient;
    }

    /**
     * Writes the data to a temporary file first and then replaces the cache file with it, so the cache file is always either the old or the new
     * complete image, even if the game gets closed while writing.
     */
    private void store(String url, byte[] data) {
        String fileName = fileName(url);
        Path file = this.directory.resolve(fileName);
        Path tempFile = this.directory.resolve(fileName + TEMP_FILE_SUFFIX);
        try {
            Files.createDirectories(this.directory);
            Files.write(tempFile, data);
            Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to cache the early loading web texture {} at {}", url, file, ex);
        }
    }

    /**
     * Collects the body of a successful response into a byte array. Cancels the download as soon as the response turns out to be an error or bigger
     * than the limit, so the rest of the body never gets downloaded.
     */
    private static final class LimitedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {

        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private final int statusCode;
        private final long announcedLength;
        private final int maxBytes;
        private Flow.Subscription subscription;
        private byte[] buffer;
        private int size;

        private LimitedBodySubscriber(HttpResponse.ResponseInfo info, int maxBytes) {
            this.statusCode = info.statusCode();
            this.announcedLength = info.headers().firstValueAsLong("Content-Length").orElse(-1L);
            this.maxBytes = maxBytes;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return this.body;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (this.statusCode < 200 || this.statusCode >= 300) {
                fail("The server answered with HTTP " + this.statusCode);
                return;
            }
            if (this.announcedLength > this.maxBytes) {
                fail("The image has " + this.announcedLength + " bytes, more than the limit of " + this.maxBytes + " bytes");
                return;
            }
            this.buffer = new byte[(this.announcedLength > 0) ? (int) this.announcedLength : Math.min(UNKNOWN_LENGTH_BUFFER_BYTES, this.maxBytes)];
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> items) {
            if (this.body.isDone()) {
                return;
            }
            for (ByteBuffer item : items) {
                int count = item.remaining();
                if (count > this.maxBytes - this.size) {
                    fail("The image has more than the limit of " + this.maxBytes + " bytes");
                    return;
                }
                if (this.size + count > this.buffer.length) {
                    long grownLength = Math.max(this.size + (long) count, this.buffer.length * 2L);
                    this.buffer = Arrays.copyOf(this.buffer, (int) Math.min(grownLength, this.maxBytes));
                }
                item.get(this.buffer, this.size, count);
                this.size += count;
            }
        }

        @Override
        public void onError(Throwable throwable) {
            this.body.completeExceptionally(throwable);
        }

        @Override
        public void onComplete() {
            if (this.body.isDone()) {
                return;
            }
            if (this.size == 0) {
                this.body.completeExceptionally(new IOException("The server answered with an empty body"));
                return;
            }
            this.body.complete((this.size == this.buffer.length) ? this.buffer : Arrays.copyOf(this.buffer, this.size));
        }

        private void fail(String message) {
            this.subscription.cancel();
            this.body.completeExceptionally(new IOException(message));
        }

    }

}
