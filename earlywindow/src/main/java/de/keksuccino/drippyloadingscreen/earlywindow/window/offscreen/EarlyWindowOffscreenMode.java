package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import net.neoforged.fml.loading.FMLLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDLVideo;

/**
 * Dev-only off-screen mode of the early loading window, documented in TESTING_GUIDELINES.md in the project root.
 * It is the early window version of the off-screen test client mode of the common module (OffscreenTestClient).<br>
 * When the {@value #ENV_VARIABLE} environment variable is "true" in a development launch, the early window gets created hidden and
 * not focusable, and SDL runs the game as macOS background app. Minecraft keeps that app state after the handover, because SDL only sets it up once.
 * Error dialogs only get logged in this mode, because they would show up on screen.
 */
public final class EarlyWindowOffscreenMode {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String ENV_VARIABLE = "DRIPPY_TEST_OFFSCREEN";

    private static boolean enabled;

    private EarlyWindowOffscreenMode() {
    }

    /**
     * Has to get called before the early window gets created.
     */
    public static void detect() {
        // FML knows whether the game runs in production before it creates the early window
        FMLLoader loader = FMLLoader.getCurrentOrNull();
        enabled = "true".equalsIgnoreCase(System.getenv(ENV_VARIABLE)) && loader != null && !loader.isProduction();
        if (enabled) LOGGER.info("[DRIPPY LOADING SCREEN] Off-screen test client mode is active! The early loading window stays hidden and unfocused.");
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Has to get called right before SDL gets initialized.<br>
     * Running as macOS background app keeps SDL from turning the game into a regular app, so it gets no Dock icon or menu bar and can't get activated.
     */
    public static void prepareBackendInit() {
        if (!enabled) return;
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_MAC_BACKGROUND_APP, "1");
    }

    /**
     * Returns the SDL window flags the early window should get created with. In this mode, it is hidden and can't get focused.
     */
    public static long modifyWindowFlags(long flags) {
        return enabled ? (flags | SDLVideo.SDL_WINDOW_HIDDEN | SDLVideo.SDL_WINDOW_NOT_FOCUSABLE) : flags;
    }

}
