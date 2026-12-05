package de.keksuccino.drippyloadingscreen.earlywindow.window.offscreen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EarlyWindowOffscreenModeTest {

    @Test
    void activeForDevelopmentLaunches() {
        assertTrue(EarlyWindowOffscreenMode.isRequested("true", "forgeclientuserdev"));
        assertTrue(EarlyWindowOffscreenMode.isRequested("TRUE", "forgeclientdev"));
    }

    @Test
    void neverActiveInProduction() {
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", "forgeclient"));
    }

    @Test
    void needsTheEnvironmentVariable() {
        assertFalse(EarlyWindowOffscreenMode.isRequested(null, "forgeclientuserdev"));
        assertFalse(EarlyWindowOffscreenMode.isRequested("false", "forgeclientuserdev"));
        assertFalse(EarlyWindowOffscreenMode.isRequested("1", "forgeclientuserdev"));
    }

    @Test
    void notActiveWithoutKnownLaunchTarget() {
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", null));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", ""));
        assertFalse(EarlyWindowOffscreenMode.isRequested("true", "forgeserveruserdev"));
    }

}
