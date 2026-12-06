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
import org.jetbrains.annotations.Nullable;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Decodes images for the early window on any thread and uploads them as textures on the thread that draws the early window.<br>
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
     * The fallbacks are needed for vanilla assets like the Mojang logo: on some NeoForge versions, the early window module lives in a classloader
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
     * Uploads a decoded image as a new texture. Has to get called on the thread that draws the early window.<br>
     * Closing the decoded image afterwards is up to the caller.
     */
    public LoadedTexture upload(DecodedTexture decoded, Filter filter, GpuTextureFactory factory) {
        return switch (decoded) {
            case DecodedImage image -> uploadImage(image, filter, factory);
            case DecodedAnimation animation -> uploadAnimation(animation, filter, factory);
        };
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

    private static LoadedTexture uploadImage(DecodedImage image, Filter filter, GpuTextureFactory factory) {
        GpuTexture texture = factory.createTexture(image.width(), image.height(), filter);
        texture.write(image.pixels());
        return new LoadedTexture(texture, filter, null, null);
    }

    private static LoadedTexture uploadAnimation(DecodedAnimation animation, Filter filter, GpuTextureFactory factory) {
        AnimationCompositor compositor = new AnimationCompositor(animation);
        compositor.composeTo(0, 0);
        compositor.clearChangedRegion();
        GpuTexture texture = factory.createTexture(animation.width(), animation.height(), filter);
        texture.writeArgb(compositor.canvas(), 0, 0, animation.width(), animation.height());
        if (animation.frameCount() == 1) {
            return new LoadedTexture(texture, filter, null, null);
        }
        return new LoadedTexture(texture, filter, compositor, new AnimationPlayback(animation.frameDurationsNanos(), animation.loopLimit()));
    }

    /**
     * How a texture gets scaled.
     */
    public enum Filter {

        /** Sharp pixels. User images use this, like FancyMenu does for the same images. */
        NEAREST,
        /** Smooth scaling, like Minecraft uses for the Mojang Studios logo. */
        LINEAR

    }

    /**
     * A texture of the early window. Animated textures play from the first time they get drawn.<br>
     * When NeoForge hands the early window over to Minecraft, the texture moves from the OpenGL context of the early window to the render backend of
     * Minecraft ({@link #moveOffGpu()}, {@link #moveToGpu(GpuTextureFactory)}). Animations keep playing where they were.
     */
    public static final class LoadedTexture implements EarlyLoadingCanvas.Texture {

        private final int width;
        private final int height;
        private final Filter filter;
        @Nullable
        private GpuTexture texture;
        /** The RGBA pixels of a static texture while it is off the GPU. */
        @Nullable
        private ByteBuffer offGpuPixels;
        @Nullable
        private AnimationCompositor compositor;
        @Nullable
        private AnimationPlayback playback;

        LoadedTexture(GpuTexture texture, Filter filter, @Nullable AnimationCompositor compositor, @Nullable AnimationPlayback playback) {
            this.width = texture.width();
            this.height = texture.height();
            this.filter = filter;
            this.texture = texture;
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
         * The GPU texture, showing the frame of the given time. Has to get called on the thread that draws the early window, because animated textures
         * upload their new frame here.
         *
         * @throws IllegalStateException If the texture is off the GPU.
         */
        public GpuTexture currentTexture(long nowNanos) {
            if (this.texture == null) {
                throw new IllegalStateException("[DRIPPY LOADING SCREEN] The early window texture is not on the GPU!");
            }
            if (this.playback != null) {
                updateAnimation(this.texture, nowNanos);
            }
            return this.texture;
        }

        private void updateAnimation(GpuTexture texture, long nowNanos) {
            this.playback.update(nowNanos);
            if (this.compositor.composeTo(this.playback.play(), this.playback.frameIndex())) {
                texture.writeArgb(this.compositor.canvas(), this.compositor.changedX(), this.compositor.changedY(), this.compositor.changedWidth(), this.compositor.changedHeight());
                this.compositor.clearChangedRegion();
            }
            // The last frame stays in the texture, so the frames and the canvas aren't needed anymore
            if (this.playback.isFinished()) {
                this.compositor = null;
                this.playback = null;
            }
        }

        /**
         * Takes the texture off the GPU, because the graphics context it lives in goes away. Animated textures keep their canvas, static textures read
         * their pixels back. Has to get called on the thread that draws the early window.
         */
        public void moveOffGpu() {
            if (this.texture == null) {
                return;
            }
            try {
                if (this.compositor == null) {
                    this.offGpuPixels = this.texture.read();
                }
            } finally {
                this.texture.close();
                this.texture = null;
            }
        }

        /**
         * Puts the texture back on the GPU, after {@link #moveOffGpu()}. Has to get called on the thread that draws the early window.
         */
        public void moveToGpu(GpuTextureFactory factory) {
            if (this.texture != null) {
                return;
            }
            GpuTexture moved = factory.createTexture(this.width, this.height, this.filter);
            // Set first, so delete() also deletes the new texture if writing its pixels fails
            this.texture = moved;
            if (this.compositor != null) {
                moved.writeArgb(this.compositor.canvas(), 0, 0, this.width, this.height);
                this.compositor.clearChangedRegion();
            } else {
                // Without read-back pixels (reading them back failed), the texture stays transparent instead of showing undefined pixels
                ByteBuffer pixels = (this.offGpuPixels != null) ? this.offGpuPixels : MemoryUtil.memCalloc(this.width * this.height * 4);
                try {
                    moved.write(pixels);
                } finally {
                    MemoryUtil.memFree(pixels);
                    this.offGpuPixels = null;
                }
            }
        }

        /**
         * Deletes the GPU texture, or frees the pixels if the texture is off the GPU. Has to get called on the thread that draws the early window.
         */
        public void delete() {
            if (this.texture != null) {
                this.texture.close();
                this.texture = null;
            }
            if (this.offGpuPixels != null) {
                MemoryUtil.memFree(this.offGpuPixels);
                this.offGpuPixels = null;
            }
            this.compositor = null;
            this.playback = null;
        }

    }

}
