package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

/**
 * A decoded image, ready to get uploaded on the thread that draws the early window with
 * {@link EarlyWindowTextureLoader#upload(DecodedTexture, EarlyWindowTextureLoader.Filter, GpuTextureFactory)}. Decoding works on any thread.
 */
public sealed interface DecodedTexture extends AutoCloseable permits DecodedImage, DecodedAnimation {

    /** Width in pixels. */
    int width();

    /** Height in pixels. */
    int height();

    /**
     * Frees the native memory of the decoded pixels, if there is any. Uploaded textures stay usable, so the decoded texture can get closed right after uploading it.
     */
    @Override
    void close();

}
