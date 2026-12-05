package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import net.neoforged.fml.loading.FMLLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

/**
 * Dev-only off-screen mode of the early loading window, documented in TESTING_GUIDELINES.md in the project root.
 * It is the early window version of the off-screen test client mode of the common module (OffscreenTestClient).<br>
 * When the {@value #ENV_VARIABLE} environment variable is "true" in a development launch, the early window gets created hidden and
 * without focus. NeoForge hands this window over to Minecraft, so the game window stays hidden too, even when Drippy's own mod doesn't
 * get loaded (for example because a dependency is missing). Error dialogs only get logged in this mode, because they would show up on screen.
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
     * Has to get called right before GLFW gets initialized.<br>
     * Disabling the macOS menu bar keeps GLFW from turning the game into a regular app, so it gets no Dock icon and can't get activated.
     */
    public static void prepareBackendInit() {
        if (!enabled) return;
        GLFW.glfwInitHint(GLFW.GLFW_COCOA_MENUBAR, GLFW.GLFW_FALSE);
    }

    /**
     * Has to get called after all other window hints of the early window and before it gets created.
     */
    public static void prepareWindowCreation() {
        if (!enabled) return;
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
    }

}
