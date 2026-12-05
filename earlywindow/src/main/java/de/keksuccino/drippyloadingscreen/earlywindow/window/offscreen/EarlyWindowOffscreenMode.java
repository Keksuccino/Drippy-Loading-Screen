package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import java.util.Set;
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
    private static final String LAUNCH_TARGET_ARGUMENT = "--launchTarget";
    // NeoForge's dev client launch targets. FML only knows whether the game runs in production after the early window got created,
    // so the mode reads the launch target from the launch arguments instead.
    private static final Set<String> DEVELOPMENT_LAUNCH_TARGETS = Set.of("forgeclientdev", "forgeclientuserdev");

    private static boolean enabled;

    private EarlyWindowOffscreenMode() {
    }

    /**
     * Has to get called before the early window gets created.
     */
    public static void detect(String[] launchArguments) {
        enabled = isRequested(System.getenv(ENV_VARIABLE), launchArguments);
        if (enabled) LOGGER.info("[DRIPPY LOADING SCREEN] Off-screen test client mode is active! The early loading window stays hidden and unfocused.");
    }

    static boolean isRequested(String environmentValue, String[] launchArguments) {
        return "true".equalsIgnoreCase(environmentValue) && isDevelopmentLaunch(launchArguments);
    }

    static boolean isDevelopmentLaunch(String[] launchArguments) {
        if (launchArguments == null) return false;
        for (int i = 0; i < launchArguments.length - 1; i++) {
            if (LAUNCH_TARGET_ARGUMENT.equals(launchArguments[i])) {
                return DEVELOPMENT_LAUNCH_TARGETS.contains(launchArguments[i + 1]);
            }
        }
        return false;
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
