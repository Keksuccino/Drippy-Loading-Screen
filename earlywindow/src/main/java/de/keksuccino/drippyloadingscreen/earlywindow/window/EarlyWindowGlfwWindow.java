package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.config.EarlyWindowLaunchSize;
import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import java.util.Locale;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * The GLFW window of the early loading screen, which NeoForge hands over to Minecraft once Minecraft starts.<br>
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
     * Creates and shows the window. Has to get called on the main thread.
     */
    void create(EarlyWindowLaunchSize size, String title) {
        GLFWErrorCallback.createPrint(System.err).set();
        EarlyWindowOffscreenMode.prepareBackendInit();
        if (!GLFW.glfwInit()) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to initialize GLFW for Drippy early window!");
        }
        this.windowWidth = size.width();
        this.windowHeight = size.height();

        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_NATIVE_CONTEXT_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_TRUE);
        EarlyWindowOffscreenMode.prepareWindowCreation();

        this.handle = GLFW.glfwCreateWindow(this.windowWidth, this.windowHeight, title, 0L, 0L);
        if (this.handle == 0L) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create Drippy early window! " + readLastGlfwError());
        }
        center();
        // Off-screen test clients stay windowed, because maximizing can show the window
        if (size.maximized() && !EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwMaximizeWindow(this.handle);
        }
        updateFramebufferSize();
        GLFW.glfwSetFramebufferSizeCallback(this.handle, (window, width, height) -> {
            this.framebufferWidth = Math.max(1, width);
            this.framebufferHeight = Math.max(1, height);
        });
        if (!EarlyWindowOffscreenMode.isEnabled()) {
            GLFW.glfwShowWindow(this.handle);
        }
    }

    private void center() {
        long primaryMonitor = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode videoMode = (primaryMonitor != 0L) ? GLFW.glfwGetVideoMode(primaryMonitor) : null;
        if (videoMode != null) {
            GLFW.glfwSetWindowPos(this.handle, Math.max(0, videoMode.width() - this.windowWidth) / 2, Math.max(0, videoMode.height() - this.windowHeight) / 2);
        }
    }

    /**
     * Reads position and size of the window from GLFW, for {@code positionWindow} of the window handoff. Main thread only.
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

    /**
     * The OpenGL version of the context the window got, like {@code 4.1}, read the same way as by NeoForge's own early window. Main thread only.
     */
    String glVersion() {
        return GLFW.glfwGetWindowAttrib(this.handle, GLFW.GLFW_CONTEXT_VERSION_MAJOR) + "." + GLFW.glfwGetWindowAttrib(this.handle, GLFW.GLFW_CONTEXT_VERSION_MINOR);
    }

    static String readLastGlfwError() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var descriptionPointer = stack.mallocPointer(1);
            int error = GLFW.glfwGetError(descriptionPointer);
            if (error == GLFW.GLFW_NO_ERROR) {
                return "";
            }
            long descriptionAddress = descriptionPointer.get(0);
            String description = (descriptionAddress == 0L) ? "" : MemoryUtil.memUTF8(descriptionAddress);
            return String.format(Locale.ROOT, "GLFW error [0x%X] %s", error, description);
        }
    }

}
