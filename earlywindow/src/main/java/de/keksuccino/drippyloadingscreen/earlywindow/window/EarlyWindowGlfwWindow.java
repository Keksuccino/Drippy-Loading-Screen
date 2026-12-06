package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.system.MemoryStack;

/**
 * The GLFW window of the early loading screen, which Drippy takes over from Forge's early loading screen and hands over to Minecraft once Minecraft
 * starts.<br>
 * GLFW only allows window functions on the main thread, so everything except the context and buffer functions has to get called there.
 */
final class EarlyWindowGlfwWindow {

    private long handle;
    private int windowX;
    private int windowY;
    private int windowWidth;
    private int windowHeight;
    // Written by the framebuffer size callback on the main thread, read by the render thread
    private volatile int framebufferWidth = 1;
    private volatile int framebufferHeight = 1;

    /**
     * Takes the window over that Forge's early loading screen handed over, which leaves its GL context current on the calling thread. Forge already
     * created the window with the size of its config, so Drippy's window size options get applied by resizing it. Has to get called on the main thread.
     *
     * @param widthOverride Drippy's window width option, or 0 or less to keep the width of Forge.
     * @param heightOverride Drippy's window height option, or 0 or less to keep the height of Forge.
     */
    void takeOver(long handle, int widthOverride, int heightOverride) {
        this.handle = handle;
        // The render thread needs the GL context
        GLFW.glfwMakeContextCurrent(0L);
        EarlyWindowOffscreenMode.hideTakenOverWindow(handle);
        updateBounds();
        boolean maximized = GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
        if ((widthOverride > 0 || heightOverride > 0) && !maximized) {
            this.windowWidth = (widthOverride > 0) ? widthOverride : this.windowWidth;
            this.windowHeight = (heightOverride > 0) ? heightOverride : this.windowHeight;
            GLFW.glfwSetWindowSize(handle, this.windowWidth, this.windowHeight);
            center();
        }
        updateFramebufferSize();
        GLFW.glfwSetFramebufferSizeCallback(this.handle, (window, width, height) -> {
            this.framebufferWidth = Math.max(1, width);
            this.framebufferHeight = Math.max(1, height);
        });
    }

    private void center() {
        long primaryMonitor = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode videoMode = (primaryMonitor != 0L) ? GLFW.glfwGetVideoMode(primaryMonitor) : null;
        if (videoMode != null) {
            GLFW.glfwSetWindowPos(this.handle, Math.max(0, videoMode.width() - this.windowWidth) / 2, Math.max(0, videoMode.height() - this.windowHeight) / 2);
        }
    }

    /**
     * Reads position and size of the window from GLFW. Main thread only.
     */
    void updateBounds() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            var x = stack.mallocInt(1);
            var y = stack.mallocInt(1);
            GLFW.glfwGetWindowSize(this.handle, width, height);
            GLFW.glfwGetWindowPos(this.handle, x, y);
            this.windowWidth = Math.max(1, width.get(0));
            this.windowHeight = Math.max(1, height.get(0));
            this.windowX = x.get(0);
            this.windowY = y.get(0);
        }
    }

    /**
     * Reads the framebuffer size from GLFW. Main thread only. While the window has its callbacks, the size stays up to date by itself.
     */
    void updateFramebufferSize() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            GLFW.glfwGetFramebufferSize(this.handle, width, height);
            this.framebufferWidth = Math.max(1, width.get(0));
            this.framebufferHeight = Math.max(1, height.get(0));
        }
    }

    /**
     * Removes the callbacks of the early window, so Minecraft can set its own. Main thread only.
     */
    void clearCallbacks() {
        Callbacks.glfwFreeCallbacks(this.handle);
    }

    long handle() {
        return this.handle;
    }

    int framebufferWidth() {
        return this.framebufferWidth;
    }

    int framebufferHeight() {
        return this.framebufferHeight;
    }

    int windowX() {
        return this.windowX;
    }

    int windowY() {
        return this.windowY;
    }

    int windowWidth() {
        return this.windowWidth;
    }

    int windowHeight() {
        return this.windowHeight;
    }

}
