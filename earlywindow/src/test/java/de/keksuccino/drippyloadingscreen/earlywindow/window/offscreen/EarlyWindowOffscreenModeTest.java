package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EarlyWindowOffscreenModeTest {

    private static final String[] USERDEV_LAUNCH = {"--gameDir", ".", "--launchTarget", "forgeclientuserdev", "--username", "Dev"};
    private static final String[] NEOFORGE_DEV_LAUNCH = {"--launchTarget", "forgeclientdev"};
    private static final String[] PRODUCTION_LAUNCH = {"--username", "Player", "--launchTarget", "forgeclient", "--version", "1.21.1"};

    @Test
    void activeForDevelopmentLaunches() {
        assertTrue(EarlyWindowOffscreenMode.isRequested("true", USERDEV_LAUNCH));
        assertTrue(EarlyWindowOffscreenMode.isRequested("TRUE", NEOFORGE_DEV_LAUNCH));
    }

    @Test
    void neverActiveInProduction() {
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", PRODUCTION_LAUNCH));
    }

    @Test
    void needsTheEnvironmentVariable() {
        assertFalse(EarlyWindowOffscreenMode.isRequested(null, USERDEV_LAUNCH));
        assertFalse(EarlyWindowOffscreenMode.isRequested("false", USERDEV_LAUNCH));
        assertFalse(EarlyWindowOffscreenMode.isRequested("1", USERDEV_LAUNCH));
    }

    @Test
    void notActiveWithoutKnownLaunchTarget() {
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", null));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", new String[0]));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", new String[] {"--username", "Dev"}));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", new String[] {"--launchTarget"}));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", new String[] {"--launchTarget", "forgeserveruserdev"}));
    }

}
