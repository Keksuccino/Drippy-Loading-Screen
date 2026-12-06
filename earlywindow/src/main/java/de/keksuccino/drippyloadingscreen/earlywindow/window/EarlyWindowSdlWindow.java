package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen.EarlyWindowOffscreenMode;
import java.nio.IntBuffer;
import net.neoforged.fml.loading.EarlyLoadingScreenController.WindowState;
import net.neoforged.fml.loading.FMLConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_DisplayMode;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_Rect;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * The SDL window of the early loading screen and its OpenGL context.<br>
 * SDL init, hints, window flags and context attributes are the same as the ones of vanilla ({@code RenderSystem#initBackendSystem()} and
 * {@code GlBackend#createWindow}) and NeoForge's own early window ({@code DisplayWindow} of FML's earlydisplay module).<br><br>
 *
 * Threading: {@link #create}, {@link #pollEvents()}, {@link #pumpEvents()}, {@link #captureState()} and {@link #destroy()} have to run on the
 * main thread, because SDL needs window and context creation, events and window changes on the main thread (on macOS the thread that runs AppKit).
 * The render thread takes the GL context over with {@link #makeContextCurrent()} and gives it back with {@link #releaseContext()}.
 * The size getters can get called from any thread.
 */
public final class EarlyWindowSdlWindow {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final int MINIMUM_WIDTH = 320;
    private static final int MINIMUM_HEIGHT = 240;
    private static final long SLOW_SDL_INIT_NANOS = 1_000_000_000L;

    private final long handle;
    private long glContext;
    private boolean pollEvents = true;
    // Written by the main thread when it polls events, read by the render thread
    private volatile int width;
    private volatile int height;
    private volatile int framebufferWidth;
    private volatile int framebufferHeight;

    private EarlyWindowSdlWindow(long handle, long glContext) {
        this.handle = handle;
        this.glContext = glContext;
    }

    /**
     * Initializes SDL, creates the window centered on the primary display and creates its OpenGL context.
     * The context is not current on any thread afterward, so the render thread can take it over.
     *
     * @param width the window width in screen coordinates
     * @param height the window height in screen coordinates
     * @throws IllegalStateException if SDL, the window or the context can't get created. Everything created until then gets released again.
     */
    public static EarlyWindowSdlWindow create(String title, int width, int height, boolean maximized) {
        initSdl();
        long handle = 0L;
        try {
            configureContextAttributes();
            int primaryDisplay = SDLVideo.SDL_GetPrimaryDisplay();
            if (primaryDisplay == 0) {
                throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to find the primary display: " + SDLError.SDL_GetError());
            }
            SDL_DisplayMode displayMode = SDLVideo.SDL_GetDesktopDisplayMode(primaryDisplay);
            if (displayMode == null) {
                throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to get the resolution of the primary display: " + SDLError.SDL_GetError());
            }
            // The window gets shown after positioning it, so it doesn't jump on screen
            long flags = SDLVideo.SDL_WINDOW_OPENGL | SDLVideo.SDL_WINDOW_RESIZABLE | SDLVideo.SDL_WINDOW_HIGH_PIXEL_DENSITY | SDLVideo.SDL_WINDOW_HIDDEN;
            handle = SDLVideo.SDL_CreateWindow(title, width, height, EarlyWindowOffscreenMode.modifyWindowFlags(flags));
            if (handle == 0L) {
                throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create the early window: " + SDLError.SDL_GetError());
            }
            SDLVideo.SDL_SetWindowMinimumSize(handle, MINIMUM_WIDTH, MINIMUM_HEIGHT);
            center(handle, primaryDisplay, displayMode);
            if (maximized) {
                SDLVideo.SDL_MaximizeWindow(handle);
            }
            if (!EarlyWindowOffscreenMode.isEnabled() && !SDLVideo.SDL_ShowWindow(handle)) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to show the early window: {}", SDLError.SDL_GetError());
            }
            EarlyWindowSdlWindow window = new EarlyWindowSdlWindow(handle, createContext(handle));
            window.updateSizes();
            window.pollEvents();
            return window;
        } catch (RuntimeException ex) {
            if (handle != 0L) {
                SDLVideo.SDL_DestroyWindow(handle);
            }
            SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_VIDEO);
            throw ex;
        }
    }

    private static void initSdl() {
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_NAME_STRING, "Minecraft");
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_IDENTIFIER_STRING, "com.mojang.minecraft");
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_CREATOR_STRING, "Mojang Studios");
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_COPYRIGHT_STRING, "Copyright Mojang AB.");
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_URL_STRING, "https://www.minecraft.net");
        SDLInit.SDL_SetAppMetadataProperty(SDLInit.SDL_PROP_APP_METADATA_TYPE_STRING, "game");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_NO_SIGNAL_HANDLERS, "1");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_VIDEO_MINIMIZE_ON_FOCUS_LOSS, "0");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_QUIT_ON_LAST_WINDOW_CLOSE, "0");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_MOUSE_FOCUS_CLICKTHROUGH, "1");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_ENABLE_SCREEN_KEYBOARD, "0");
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_IME_IMPLEMENTED_UI, "composition");
        EarlyWindowOffscreenMode.prepareBackendInit();
        long start = System.nanoTime();
        if (!SDLInit.SDL_Init(SDLInit.SDL_INIT_VIDEO)) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to initialize SDL for the early window: " + SDLError.SDL_GetError());
        }
        long duration = System.nanoTime() - start;
        if (duration > SLOW_SDL_INIT_NANOS) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] SDL_Init took {} seconds.", duration / 1.0e9);
        }
    }

    /**
     * OpenGL 3.3 core profile with an sRGB-capable framebuffer, like vanilla's OpenGL backend requests it.
     */
    private static void configureContextAttributes() {
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MAJOR_VERSION, 3);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_MINOR_VERSION, 3);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_PROFILE_MASK, SDLVideo.SDL_GL_CONTEXT_PROFILE_CORE);
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_FRAMEBUFFER_SRGB_CAPABLE, 1);
        int contextFlags = SDLVideo.SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG;
        if (FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.DEBUG_OPENGL)) {
            contextFlags |= SDLVideo.SDL_GL_CONTEXT_DEBUG_FLAG;
        }
        SDLVideo.SDL_GL_SetAttribute(SDLVideo.SDL_GL_CONTEXT_FLAGS, contextFlags);
    }

    private static void center(long handle, int display, SDL_DisplayMode displayMode) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int displayX = 0;
            int displayY = 0;
            SDL_Rect bounds = SDL_Rect.malloc(stack);
            if (SDLVideo.SDL_GetDisplayBounds(display, bounds)) {
                displayX = bounds.x();
                displayY = bounds.y();
            } else {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to get the bounds of the primary display: {}", SDLError.SDL_GetError());
            }
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            SDLVideo.SDL_GetWindowSize(handle, width, height);
            if (!SDLVideo.SDL_SetWindowPosition(handle, displayX + (displayMode.w() - width.get(0)) / 2, displayY + (displayMode.h() - height.get(0)) / 2)) {
                LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to center the early window: {}", SDLError.SDL_GetError());
            }
        }
    }

    /**
     * SDL needs the context to get created on the main thread. On macOS, attaching a context to its window has to run on the main thread
     * and would deadlock when the render thread does it, because the main thread is busy loading the game. Once attached, the render thread can
     * make it current without the main thread.
     */
    private static long createContext(long handle) {
        long context = SDLVideo.SDL_GL_CreateContext(handle);
        if (context == 0L) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create the OpenGL context of the early window: " + SDLError.SDL_GetError());
        }
        // The context is current after its creation, and the swap interval belongs to the current context
        SDLVideo.SDL_GL_SetSwapInterval(1);
        SDLVideo.SDL_GL_MakeCurrent(MemoryUtil.NULL, MemoryUtil.NULL);
        return context;
    }

    private void updateSizes() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            if (SDLVideo.SDL_GetWindowSize(this.handle, width, height)) {
                this.width = Math.max(1, width.get(0));
                this.height = Math.max(1, height.get(0));
            }
            if (SDLVideo.SDL_GetWindowSizeInPixels(this.handle, width, height)) {
                this.framebufferWidth = Math.max(1, width.get(0));
                this.framebufferHeight = Math.max(1, height.get(0));
            }
        }
    }

    public long handle() {
        return this.handle;
    }

    /**
     * The window width in screen coordinates.
     */
    public int width() {
        return this.width;
    }

    /**
     * The window height in screen coordinates.
     */
    public int height() {
        return this.height;
    }

    /**
     * The framebuffer width in pixels.
     */
    public int framebufferWidth() {
        return this.framebufferWidth;
    }

    /**
     * The framebuffer height in pixels.
     */
    public int framebufferHeight() {
        return this.framebufferHeight;
    }

    /**
     * Makes the OpenGL context current on the calling thread.
     */
    public void makeContextCurrent() {
        if (!SDLVideo.SDL_GL_MakeCurrent(this.handle, this.glContext)) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to make the OpenGL context of the early window current: " + SDLError.SDL_GetError());
        }
    }

    /**
     * Releases the OpenGL context from the calling thread.
     */
    public void releaseContext() {
        SDLVideo.SDL_GL_MakeCurrent(MemoryUtil.NULL, MemoryUtil.NULL);
    }

    /**
     * Has to get called on the thread the OpenGL context is current on.
     */
    public void swapBuffers() {
        SDLVideo.SDL_GL_SwapWindow(this.handle);
    }

    /**
     * Polls all SDL events and keeps track of the window size. Does nothing after {@link #stopEventPolling()}.
     */
    public void pollEvents() {
        if (!this.pollEvents) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_Event event = SDL_Event.malloc(stack);
            while (SDLEvents.SDL_PollEvent(event)) {
                if (SDLEvents.SDL_GetWindowFromEvent(event) != this.handle) {
                    continue;
                }
                int type = event.type();
                if (type == SDLEvents.SDL_EVENT_WINDOW_RESIZED) {
                    this.width = Math.max(1, event.window().data1());
                    this.height = Math.max(1, event.window().data2());
                } else if (type == SDLEvents.SDL_EVENT_WINDOW_PIXEL_SIZE_CHANGED) {
                    this.framebufferWidth = Math.max(1, event.window().data1());
                    this.framebufferHeight = Math.max(1, event.window().data2());
                }
            }
        }
    }

    /**
     * Stops polling events, because SDL has only one event queue and Minecraft's own window needs the events once it exists.
     */
    public void stopEventPolling() {
        this.pollEvents = false;
    }

    /**
     * Lets SDL process the pending window system events and main thread tasks without taking any event out of its queue.<br>
     * On macOS, the render thread updates the OpenGL context after the window changed (resize, other display) in {@link #swapBuffers()} and waits for
     * the main thread to run that update. So the main thread has to call this while it waits for the render thread, or both threads wait forever.
     */
    public void pumpEvents() {
        SDLEvents.SDL_PumpEvents();
    }

    /**
     * The state Minecraft's window takes over from this window at the handover.
     */
    public WindowState captureState() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x = stack.mallocInt(1);
            IntBuffer y = stack.mallocInt(1);
            boolean positionValid = SDLVideo.SDL_GetWindowPosition(this.handle, x, y);
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            if (!SDLVideo.SDL_GetWindowSize(this.handle, width, height)) {
                width.put(0, this.width);
                height.put(0, this.height);
            }
            long flags = SDLVideo.SDL_GetWindowFlags(this.handle);
            return new WindowState(
                    positionValid ? x.get(0) : 0,
                    positionValid ? y.get(0) : 0,
                    width.get(0),
                    height.get(0),
                    positionValid,
                    (flags & SDLVideo.SDL_WINDOW_MINIMIZED) != 0,
                    (flags & SDLVideo.SDL_WINDOW_MAXIMIZED) != 0,
                    (flags & SDLVideo.SDL_WINDOW_FULLSCREEN) != 0);
        }
    }

    /**
     * Destroys the OpenGL context. It must not be current on any other thread.
     */
    public void destroyGlContext() {
        if (this.glContext != 0L) {
            SDLVideo.SDL_GL_DestroyContext(this.glContext);
            this.glContext = 0L;
        }
    }

    /**
     * Destroys the OpenGL context and the window, and gives SDL's video subsystem back. SDL stays initialized for Minecraft, because Minecraft
     * initialized it again for its own window before the handover.
     */
    public void destroy() {
        destroyGlContext();
        SDLVideo.SDL_DestroyWindow(this.handle);
        SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_VIDEO);
    }

}
