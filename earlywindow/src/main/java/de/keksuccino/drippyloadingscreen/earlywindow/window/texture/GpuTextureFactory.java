package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import de.keksuccino.drippyloadingscreen.earlywindow.window.texture.EarlyWindowTextureLoader.Filter;

/**
 * Creates the textures of the early window on the GPU. Until NeoForge hands the early window over to Minecraft, they live in the OpenGL context
 * of the early window, afterward in the render backend Minecraft hands over. Has to get used on the thread that draws the early window.
 */
public interface GpuTextureFactory {

    /**
     * Creates a texture with undefined pixels, clamped at its edges.
     */
    GpuTexture createTexture(int width, int height, Filter filter);

}
