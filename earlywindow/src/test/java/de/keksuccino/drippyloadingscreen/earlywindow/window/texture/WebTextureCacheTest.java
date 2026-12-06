package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WebTextureCacheTest {

    private static final int MAX_BYTES = 1024;
    private static final byte[] IMAGE = "pretend this is an image".getBytes(StandardCharsets.UTF_8);
    private static final byte[] OLD_IMAGE = "the image of the last launch".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tempDir;

    private HttpServer server;
    private Path cacheDirectory;
    private WebTextureCache cache;

    @BeforeEach
    void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.createContext("/image.png", exchange -> respond(exchange, 200, IMAGE, IMAGE.length));
        this.server.createContext("/missing.png", exchange -> respond(exchange, 404, IMAGE, IMAGE.length));
        this.server.createContext("/empty.png", exchange -> respond(exchange, 200, new byte[0], -1));
        this.server.createContext("/announced-too-big.png", exchange -> respond(exchange, 200, new byte[MAX_BYTES + 1], MAX_BYTES + 1));
        // A length of 0 makes the server send the body in chunks, without announcing its length
        this.server.createContext("/streamed-too-big.png", exchange -> respond(exchange, 200, new byte[MAX_BYTES * 4], 0));
        this.server.start();
        this.cacheDirectory = this.tempDir.resolve("early_loading_cache");
        this.cache = new WebTextureCache(this.cacheDirectory, MAX_BYTES);
    }

    @AfterEach
    void stopServer() {
        this.cache.close();
        this.server.stop(0);
    }

    private static void respond(HttpExchange exchange, int status, byte[] body, long announcedLength) throws IOException {
        try (OutputStream output = exchange.getResponseBody()) {
            exchange.sendResponseHeaders(status, announcedLength);
            output.write(body);
        } catch (IOException ignored) {
            // The client cancels oversized downloads
        } finally {
            exchange.close();
        }
    }

    private String url(String path) {
        return "http://" + this.server.getAddress().getHostString() + ":" + this.server.getAddress().getPort() + path;
    }

    private static byte[] await(CompletableFuture<byte[]> download) throws Exception {
        return download.get(20, TimeUnit.SECONDS);
    }

    private static void assertDownloadFails(CompletableFuture<byte[]> download) {
        ExecutionException exception = assertThrows(ExecutionException.class, () -> await(download));
        assertInstanceOf(IOException.class, exception.getCause());
    }

    private List<String> cacheFileNames() throws IOException {
        try (Stream<Path> files = Files.list(this.cacheDirectory)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void cacheFilesAreNamedAfterTheSha256OfTheirUrl() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", WebTextureCache.fileName("abc"));
        assertFalse(WebTextureCache.fileName("https://example.com/a.png").equals(WebTextureCache.fileName("https://example.com/b.png")));
    }

    @Test
    void onlyHttpAndHttpsPathsAreWebSources() {
        assertTrue(WebTextureCache.isWebSource("https://example.com/logo.png"));
        assertTrue(WebTextureCache.isWebSource(" HTTP://example.com/logo.png"));
        assertFalse(WebTextureCache.isWebSource("/config/fancymenu/assets/logo.png"));
        assertFalse(WebTextureCache.isWebSource("C:\\images\\https.png"));
    }

    @Test
    void hasNoCachedCopyBeforeTheFirstDownload() {
        assertNull(this.cache.readCached(url("/image.png")));
    }

    @Test
    void downloadStoresTheImageInTheCache() throws Exception {
        String url = url("/image.png");

        assertArrayEquals(IMAGE, await(this.cache.download(url)));

        assertArrayEquals(IMAGE, this.cache.readCached(url));
        assertEquals(List.of(WebTextureCache.fileName(url)), cacheFileNames());
    }

    @Test
    void downloadReplacesTheCachedCopy() throws Exception {
        String url = url("/image.png");
        Files.createDirectories(this.cacheDirectory);
        Files.write(this.cacheDirectory.resolve(WebTextureCache.fileName(url)), OLD_IMAGE);
        assertArrayEquals(OLD_IMAGE, this.cache.readCached(url));

        await(this.cache.download(url));

        assertArrayEquals(IMAGE, this.cache.readCached(url));
    }

    @Test
    void failedDownloadKeepsTheCachedCopy() throws Exception {
        String url = url("/missing.png");
        Files.createDirectories(this.cacheDirectory);
        Files.write(this.cacheDirectory.resolve(WebTextureCache.fileName(url)), OLD_IMAGE);

        assertDownloadFails(this.cache.download(url));

        assertArrayEquals(OLD_IMAGE, this.cache.readCached(url));
    }

    @Test
    void emptyBodyFails() {
        assertDownloadFails(this.cache.download(url("/empty.png")));
        assertFalse(Files.exists(this.cacheDirectory));
    }

    @Test
    void downloadsOverTheLimitGetCancelled() {
        assertDownloadFails(this.cache.download(url("/announced-too-big.png")));
        assertDownloadFails(this.cache.download(url("/streamed-too-big.png")));
        assertFalse(Files.exists(this.cacheDirectory));
    }

    @Test
    void invalidUrlFails() {
        assertThrows(ExecutionException.class, () -> await(this.cache.download("https://exa mple.com/logo.png")));
    }

    @Test
    void downloadsAfterClosingFail() {
        this.cache.close();

        assertDownloadFails(this.cache.download(url("/image.png")));
    }

    @Test
    void removeUnusedOnlyKeepsFilesOfUsedUrls() throws IOException {
        String used = "https://example.com/used.png";
        String unused = "https://example.com/unused.png";
        Files.createDirectories(this.cacheDirectory);
        Files.write(this.cacheDirectory.resolve(WebTextureCache.fileName(used)), IMAGE);
        Files.write(this.cacheDirectory.resolve(WebTextureCache.fileName(unused)), IMAGE);
        Files.write(this.cacheDirectory.resolve(WebTextureCache.fileName(used) + ".tmp"), IMAGE);
        Files.write(this.cacheDirectory.resolve("something_else.txt"), IMAGE);

        this.cache.removeUnused(List.of(used));

        assertEquals(List.of(WebTextureCache.fileName(used)), cacheFileNames());
    }

    @Test
    void removeUnusedDoesNotCreateTheCacheDirectory() {
        this.cache.removeUnused(List.of());

        assertFalse(Files.exists(this.cacheDirectory));
    }

}
