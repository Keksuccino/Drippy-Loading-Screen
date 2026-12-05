package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

/**
 * Dev-only off-screen mode of the early loading window, documented in TESTING_GUIDELINES.md in the project root.
 * It is the early window version of the off-screen test client mode of the common module (OffscreenTestClient).<br>
 * Forge creates its early window before Drippy's early window module runs, so the window can only get hidden once Drippy takes it over.
 * When the {@value #ENV_VARIABLE} environment variable is "true" in a development launch, the window gets hidden right after the takeover.
 * Forge hands this window over to Minecraft, so the game window stays hidden too. Error dialogs only get logged in this mode, because they
 * would show up on screen.
 */
public final class EarlyWindowOffscreenMode {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String ENV_VARIABLE = "DRIPPY_TEST_OFFSCREEN";
    // Forge's dev client launch targets. FML only knows whether the game runs in production after Drippy's early window took the window over,
    // so the mode checks the launch target instead.
    private static final Set<String> DEVELOPMENT_LAUNCH_TARGETS = Set.of("forgeclientdev", "forgeclientuserdev");

    private static boolean enabled;

    private EarlyWindowOffscreenMode() {
    }

    /**
     * Has to get called before Drippy takes the early window over.
     *
     * @param launchTarget The launch target of ModLauncher, or {@code null} if it's unknown.
     */
    public static void detect(String launchTarget) {
        enabled = isRequested(System.getenv(ENV_VARIABLE), launchTarget);
        if (enabled) LOGGER.info("[DRIPPY LOADING SCREEN] Off-screen test client mode is active! The early loading window gets hidden as soon as Drippy takes it over.");
    }

    static boolean isRequested(String environmentValue, String launchTarget) {
        return "true".equalsIgnoreCase(environmentValue) && (launchTarget != null) && DEVELOPMENT_LAUNCH_TARGETS.contains(launchTarget);
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Hides the window of Forge's early loading screen once Drippy took it over.
     */
    public static void hideTakenOverWindow(long window) {
        if (!enabled || window == 0L) return;
        GLFW.glfwHideWindow(window);
    }

}
