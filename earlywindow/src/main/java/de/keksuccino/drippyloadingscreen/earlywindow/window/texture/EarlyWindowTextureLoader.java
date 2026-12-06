package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingCanvas;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.ellerton.japng.Png;
import net.ellerton.japng.error.PngException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Decodes images for the early window on any thread and uploads them as textures on the render thread.<br>
 * Static images get decoded by STB. APNGs get decoded by japng and become animated textures that compose their frames on the CPU and only upload the
 * changed region of the canvas when the frame changes, so an animation needs a single texture.
 */
public final class EarlyWindowTextureLoader {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int CHUNK_IDAT = 0x49444154;
    private static final int CHUNK_IEND = 0x49454E44;
    private static final int CHUNK_ACTL = 0x6163544C;

    private final Path gameDirectory;
    private final ClassLoader[] resourceLoaders;

    /**
     * Bundled textures get searched in the given loader first, then in the context loader of the calling thread, then in the system loader.<br>
     * The fallbacks are needed for vanilla assets like the Mojang logo: on some mod loader versions, the early window module lives in a classloader
     * that is isolated from the Minecraft jar, while the Minecraft jar is still reachable through the context or system loader.
     */
    public EarlyWindowTextureLoader(Path gameDirectory, ClassLoader resourceLoader) {
        this.gameDirectory = gameDirectory;
        this.resourceLoaders = collectResourceLoaders(resourceLoader != null ? resourceLoader : EarlyWindowTextureLoader.class.getClassLoader(), Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader());
    }

    static ClassLoader[] collectResourceLoaders(ClassLoader... candidates) {
        List<ClassLoader> loaders = new ArrayList<>(candidates.length);
        for (ClassLoader candidate : candidates) {
            if (candidate != null && !loaders.contains(candidate)) {
                loaders.add(candidate);
            }
        }
        return loaders.toArray(ClassLoader[]::new);
    }

    /**
     * Decodes a bundled image, like {@code assets/minecraft/textures/gui/title/mojangstudios.png}. Works on any thread.
     *
     * @return The image, or {@code null} if no resource loader has it or it can't get decoded.
     */
    public DecodedImage decodeBundled(String resourcePath) {
        byte[] data = readBundledResource(resourcePath);
        if (data == null) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Unable to locate bundled texture at {}", resourcePath);
            return null;
        }
        return decodeImage(data, resourcePath);
    }

    /**
     * Decodes an image file as a static image. Works on any thread.
     *
     * @return The image, or {@code null} if the file can't get read or decoded.
     */
    public DecodedImage decodeFile(Path file) {
        ByteBuffer encoded;
        try {
            encoded = readFile(file);
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to read texture {}", file, ex);
            return null;
        }
        try {
            return decodeImage(encoded, file.toString());
        } finally {
            MemoryUtil.memFree(encoded);
        }
    }

    /**
     * Decodes a user image of the options. APNGs become animations, everything else a static image. Works on any thread.
     *
     * @param configuredPath A path relative to the game directory or an absolute path.
     * @return The image, or {@code null} if the file doesn't exist or can't get decoded.
     */
    public DecodedTexture decodeUserTexture(String configuredPath) {
        Path file = resolveTexturePath(configuredPath);
        if (file == null) {
            return null;
        }
        if (isAnimatedPng(file)) {
            try (InputStream stream = new BufferedInputStream(Files.newInputStream(file))) {
                DecodedAnimation animation = decodeApng(stream, file.toString());
                if (animation != null) {
                    return animation;
                }
            } catch (IOException ex) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to read APNG texture {}", file, ex);
            }
        }
        return decodeFile(file);
    }

    /**
     * Decodes a user image from its encoded data. APNGs become animations, everything else a static image. Works on any thread.
     *
     * @return The image, or {@code null} if the data can't get decoded.
     */
    public DecodedTexture decodeUserTexture(byte[] data, String label) {
        if (isAnimatedPng(data)) {
            DecodedAnimation animation = decodeApng(new ByteArrayInputStream(data), label);
            if (animation != null) {
                return animation;
            }
        }
        return decodeImage(data, label);
    }

    /**
     * Uploads a decoded image as a new texture. Has to get called on the render thread, with its GL context current.<br>
     * Closing the decoded image afterwards is up to the caller.
     */
    public LoadedTexture upload(DecodedTexture decoded, Filter filter) {
        // Java 17 has no pattern matching for switch. DecodedTexture is sealed, so everything else is an animation.
        if (decoded instanceof DecodedImage image) {
            return uploadImage(image, filter);
        }
        return uploadAnimation((DecodedAnimation) decoded, filter);
    }

    /**
     * Reads the raw bytes of a bundled resource, searched in the resource loaders. Works on any thread.
     *
     * @return The bytes, or {@code null} if no resource loader has the resource.
     */
    public byte[] readBundledResource(String resourcePath) {
        for (ClassLoader loader : this.resourceLoaders) {
            try (InputStream stream = loader.getResourceAsStream(resourcePath)) {
                if (stream != null) {
                    return stream.readAllBytes();
                }
            } catch (IOException e) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to read bundled texture resource {} from {}", resourcePath, loader, e);
            }
        }
        return null;
    }

    /**
     * If the data is an APNG, which is a PNG with an acTL chunk before its first IDAT chunk. Only reads the chunk headers until the image data starts,
     * so it costs almost nothing compared to decoding the image.
     */
    static boolean isAnimatedPng(byte[] data) {
        try {
            return isAnimatedPng(new ByteArrayInputStream(data));
        } catch (IOException ex) {
            return false;
        }
    }

    private static boolean isAnimatedPng(Path file) {
        try (InputStream stream = new BufferedInputStream(Files.newInputStream(file))) {
            return isAnimatedPng(stream);
        } catch (IOException ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to check if texture {} is an APNG", file, ex);
            return false;
        }
    }

    private static boolean isAnimatedPng(InputStream stream) throws IOException {
        DataInputStream input = new DataInputStream(stream);
        byte[] signature = input.readNBytes(PNG_SIGNATURE.length);
        if (!Arrays.equals(signature, PNG_SIGNATURE)) {
            return false;
        }
        try {
            while (true) {
                int length = input.readInt();
                int type = input.readInt();
                if (type == CHUNK_ACTL) {
                    return true;
                }
                if (type == CHUNK_IDAT || type == CHUNK_IEND || length < 0) {
                    return false;
                }
                // Skips the chunk data and its CRC
                input.skipNBytes(length + 4L);
            }
        } catch (EOFException ex) {
            return false;
        }
    }

    private static DecodedAnimation decodeApng(InputStream stream, String label) {
        try {
            return DecodedAnimation.fromSequence(Png.readArgb8888BitmapSequence(stream));
        } catch (PngException | RuntimeException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to decode APNG texture {}: {}", label, ex.getMessage());
            LOGGER.debug("[DRIPPY LOADING SCREEN] Detailed APNG decode failure for {}", label, ex);
            return null;
        }
    }

    private static DecodedImage decodeImage(byte[] data, String label) {
        if (data.length == 0) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to decode texture {}: it has no data", label);
            return null;
        }
        ByteBuffer encoded = MemoryUtil.memAlloc(data.length);
        try {
            encoded.put(data).flip();
            return decodeImage(encoded, label);
        } finally {
            MemoryUtil.memFree(encoded);
        }
    }

    private static DecodedImage decodeImage(ByteBuffer encoded, String label) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            IntBuffer channels = stack.mallocInt(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(encoded, width, height, channels, 4);
            if (pixels == null) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to decode texture {}: {}", label, STBImage.stbi_failure_reason());
                return null;
            }
            return new DecodedImage(width.get(0), height.get(0), pixels);
        }
    }

    /**
     * Reads the file straight into native memory, where STB needs it. The caller has to free the buffer.
     */
    private static ByteBuffer readFile(Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size <= 0 || size > Integer.MAX_VALUE) {
                throw new IOException("Unsupported file size of " + size + " bytes");
            }
            ByteBuffer buffer = MemoryUtil.memAlloc((int) size);
            try {
                while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
                    // Reads until the buffer is full or the file ends
                }
                return buffer.flip();
            } catch (IOException ex) {
                MemoryUtil.memFree(buffer);
                throw ex;
            }
        }
    }

    private Path resolveTexturePath(String configuredPath) {
        if (configuredPath == null || configuredPath.isBlank() || this.gameDirectory == null) {
            return null;
        }
        String trimmed = configuredPath.trim();
        try {
            Path candidate;
            if (trimmed.startsWith("/") || trimmed.startsWith("\\")) {
                candidate = this.gameDirectory.resolve(trimmed.substring(1));
            } else {
                Path raw = Paths.get(trimmed);
                candidate = raw.isAbsolute() ? raw : this.gameDirectory.resolve(raw);
            }
            if (!Files.isReadable(candidate)) {
                LOGGER.debug("[DRIPPY LOADING SCREEN] Configured early loading texture {} not found", candidate);
                return null;
            }
            return candidate.normalize();
        } catch (InvalidPathException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Invalid early loading texture path '{}'", configuredPath, ex);
            return null;
        }
    }

    private static LoadedTexture uploadImage(DecodedImage image, Filter filter) {
        int textureId = createTexture(filter);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, image.width(), image.height(), 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, image.pixels());
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return new LoadedTexture(textureId, image.width(), image.height(), null, null);
    }

    /**
     * The canvas holds ARGB ints, which GL reads as {@link GL12#GL_BGRA} with {@link GL12#GL_UNSIGNED_INT_8_8_8_8_REV} on every platform, so the pixels
     * get uploaded straight from the canvas, without converting or copying them first.
     */
    private static LoadedTexture uploadAnimation(DecodedAnimation animation, Filter filter) {
        AnimationCompositor compositor = new AnimationCompositor(animation);
        compositor.composeTo(0, 0);
        compositor.clearChangedRegion();
        int textureId = createTexture(filter);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, animation.width(), animation.height(), 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, compositor.canvas());
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        if (animation.frameCount() == 1) {
            return new LoadedTexture(textureId, animation.width(), animation.height(), null, null);
        }
        return new LoadedTexture(textureId, animation.width(), animation.height(), compositor, new AnimationPlayback(animation.frameDurationsNanos(), animation.loopLimit()));
    }

    /**
     * Creates a texture and leaves it bound. Clamping keeps the edges clean, because some elements get drawn with UVs slightly outside 0 to 1.
     */
    private static int createTexture(Filter filter) {
        int textureId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter.glFilter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter.glFilter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return textureId;
    }

    /**
     * Uploads the changed region of the canvas, reading it straight out of the canvas array through the unpack row length and skip settings.
     */
    private static void uploadChangedRegion(int textureId, AnimationCompositor compositor) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, compositor.canvasWidth());
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, compositor.changedX());
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, compositor.changedY());
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, compositor.changedX(), compositor.changedY(), compositor.changedWidth(), compositor.changedHeight(), GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, compositor.canvas());
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        compositor.clearChangedRegion();
    }

    /**
     * How a texture gets scaled.
     */
    public enum Filter {

        /** Sharp pixels. User images use this, like FancyMenu does for the same images. */
        NEAREST(GL11.GL_NEAREST),
        /** Smooth scaling, like Minecraft uses for the Mojang Studios logo. */
        LINEAR(GL11.GL_LINEAR);

        private final int glFilter;

        Filter(int glFilter) {
            this.glFilter = glFilter;
        }

    }

    /**
     * A texture of the early window. Animated textures play from the first time they get drawn.
     */
    public static final class LoadedTexture implements EarlyLoadingCanvas.Texture {

        private final int textureId;
        private final int width;
        private final int height;
        private AnimationCompositor compositor;
        private AnimationPlayback playback;

        private LoadedTexture(int textureId, int width, int height, AnimationCompositor compositor, AnimationPlayback playback) {
            this.textureId = textureId;
            this.width = width;
            this.height = height;
            this.compositor = compositor;
            this.playback = playback;
        }

        @Override
        public int width() {
            return this.width;
        }

        @Override
        public int height() {
            return this.height;
        }

        /**
         * The GL texture, showing the frame of the given time. Has to get called on the render thread, because animated textures upload their new frame here.
         */
        public int currentTextureId(long nowNanos) {
            if (this.playback != null) {
                updateAnimation(nowNanos);
            }
            return this.textureId;
        }

        private void updateAnimation(long nowNanos) {
            this.playback.update(nowNanos);
            if (this.compositor.composeTo(this.playback.play(), this.playback.frameIndex())) {
                uploadChangedRegion(this.textureId, this.compositor);
            }
            // The last frame stays in the texture, so the frames and the canvas aren't needed anymore
            if (this.playback.isFinished()) {
                this.compositor = null;
                this.playback = null;
            }
        }

        /**
         * Deletes the GL texture. Has to get called on the render thread.
         */
        public void delete() {
            GL11.glDeleteTextures(this.textureId);
            this.compositor = null;
            this.playback = null;
        }

    }

}
