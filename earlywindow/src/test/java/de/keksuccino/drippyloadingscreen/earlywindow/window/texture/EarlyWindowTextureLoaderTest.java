package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyWindowTextureLoaderTest {

    private static final String RESOURCE_PATH = "assets/drippy_test/textures/gui/title/test_logo.png";
    private static final byte[] OWN_BYTES = "own loader".getBytes(StandardCharsets.UTF_8);
    private static final byte[] CONTEXT_BYTES = "context loader".getBytes(StandardCharsets.UTF_8);
    private static final int[] PIXELS = {0xFFFF0000, 0x8000FF00, 0x00000000, 0xFF0000FF};

    @TempDir
    Path tempDir;

    /**
     * Creates a loader that only sees the given root, so the test classpath can't leak resources into it.
     */
    private static URLClassLoader isolatedLoader(Path root) throws IOException {
        return new URLClassLoader(new URL[]{root.toUri().toURL()}, null);
    }

    private Path rootWithResource(String name, byte[] content) throws IOException {
        Path root = Files.createDirectories(this.tempDir.resolve(name));
        Path file = root.resolve(RESOURCE_PATH);
        Files.createDirectories(file.getParent());
        Files.write(file, content);
        return root;
    }

    private Path emptyRoot(String name) throws IOException {
        return Files.createDirectories(this.tempDir.resolve(name));
    }

    private static byte[] readWithContextLoader(ClassLoader ownLoader, ClassLoader contextLoader) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(contextLoader);
        try {
            return new EarlyWindowTextureLoader(null, ownLoader).readBundledResource(RESOURCE_PATH);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    @Test
    void fallsBackToContextLoaderWhenOwnLoaderIsIsolatedFromResource() throws IOException {
        try (URLClassLoader own = isolatedLoader(emptyRoot("own")); URLClassLoader context = isolatedLoader(rootWithResource("context", CONTEXT_BYTES))) {
            assertArrayEquals(CONTEXT_BYTES, readWithContextLoader(own, context));
        }
    }

    @Test
    void prefersOwnLoaderWhenItHasResource() throws IOException {
        try (URLClassLoader own = isolatedLoader(rootWithResource("own", OWN_BYTES)); URLClassLoader context = isolatedLoader(rootWithResource("context", CONTEXT_BYTES))) {
            assertArrayEquals(OWN_BYTES, readWithContextLoader(own, context));
        }
    }

    @Test
    void returnsNullWhenNoLoaderHasResource() throws IOException {
        try (URLClassLoader own = isolatedLoader(emptyRoot("own")); URLClassLoader context = isolatedLoader(emptyRoot("context"))) {
            assertNull(readWithContextLoader(own, context));
        }
    }

    @Test
    void collectResourceLoadersKeepsOrderAndSkipsNullsAndDuplicates() throws IOException {
        try (URLClassLoader own = isolatedLoader(emptyRoot("own"))) {
            ClassLoader system = ClassLoader.getSystemClassLoader();
            assertArrayEquals(new ClassLoader[]{own, system}, EarlyWindowTextureLoader.collectResourceLoaders(own, null, own, system));
        }
    }

    @Test
    void detectsApngByAnimationControlBeforeImageData() {
        byte[] apng = new TestPngWriter(2, 2).animationControl(1, 0).frameControl(2, 2, 0, 0, 0, 0, 0, 0).imageData(2, PIXELS).finish();
        assertTrue(EarlyWindowTextureLoader.isAnimatedPng(apng));
    }

    @Test
    void skipsOtherChunksBeforeAnimationControl() {
        byte[] apng = new TestPngWriter(2, 2).chunk("tEXt", "Comment\0some text".getBytes(StandardCharsets.ISO_8859_1)).animationControl(1, 0)
                .frameControl(2, 2, 0, 0, 0, 0, 0, 0).imageData(2, PIXELS).finish();
        assertTrue(EarlyWindowTextureLoader.isAnimatedPng(apng));
    }

    @Test
    void plainPngIsNotAnimated() {
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(new TestPngWriter(2, 2).imageData(2, PIXELS).finish()));
    }

    @Test
    void animationControlAfterImageDataDoesNotMakeAnApng() {
        byte[] png = new TestPngWriter(2, 2).imageData(2, PIXELS).animationControl(1, 0).finish();
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(png));
    }

    @Test
    void dataThatIsNoPngOrEndsEarlyIsNotAnimated() {
        byte[] apng = new TestPngWriter(2, 2).animationControl(1, 0).finish();
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(new byte[0]));
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0}));
        // Cut off in the middle of the IHDR chunk, before the acTL chunk
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(Arrays.copyOf(apng, 20)));
        // Cut off right after the IHDR chunk
        assertFalse(EarlyWindowTextureLoader.isAnimatedPng(new TestPngWriter(2, 2).unfinished()));
    }

}
