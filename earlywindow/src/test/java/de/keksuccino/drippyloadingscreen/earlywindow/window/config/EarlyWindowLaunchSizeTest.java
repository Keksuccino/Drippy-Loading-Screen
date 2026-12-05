package de.keksuccino.drippyloadingscreen.earlywindow.window.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EarlyWindowLaunchSizeTest {

    private static final int CONFIG_WIDTH = 854;
    private static final int CONFIG_HEIGHT = 480;
    private static final int NO_OVERRIDE = -1;

    private static EarlyWindowLaunchSize resolve(String... arguments) {
        return EarlyWindowLaunchSize.resolve(arguments, CONFIG_WIDTH, CONFIG_HEIGHT, false, NO_OVERRIDE, NO_OVERRIDE);
    }

    private static void assertSize(EarlyWindowLaunchSize size, int width, int height, int referenceWidth, int referenceHeight) {
        assertEquals(width, size.width(), "width");
        assertEquals(height, size.height(), "height");
        assertEquals(referenceWidth, size.referenceWidth(), "reference width");
        assertEquals(referenceHeight, size.referenceHeight(), "reference height");
    }

    @Test
    void usesFmlConfigSizeWithoutSizeArguments() {
        EarlyWindowLaunchSize size = resolve("--username", "Dev", "--accessToken", "0");
        assertSize(size, CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertFalse(size.maximized());
    }

    @Test
    void launcherSizeArgumentsWinOverFmlConfig() {
        EarlyWindowLaunchSize size = resolve("--username", "Dev", "--width", "1280", "--height", "720", "--version", "1.21.1");
        assertSize(size, 1280, 720, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void supportsSizeArgumentsWithEqualsSign() {
        assertSize(resolve("--width=1920", "--height=1080"), 1920, 1080, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void resolvesEachSizeArgumentOnItsOwn() {
        assertSize(resolve("--width", "1280"), 1280, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertSize(resolve("--height", "720"), CONFIG_WIDTH, 720, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void ignoresInvalidSizeArguments() {
        assertSize(resolve("--width", "abc", "--height", "0"), CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertSize(resolve("--width=-5", "--height="), CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertSize(resolve("--width"), CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void sizeArgumentWithoutValueDoesNotSwallowNextOption() {
        assertSize(resolve("--width", "--height", "720"), CONFIG_WIDTH, 720, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void ignoresArgumentsAfterEndOfOptions() {
        EarlyWindowLaunchSize size = resolve("--", "--width", "1280", "--height", "720", "--earlywindow.maximized");
        assertSize(size, CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertFalse(size.maximized());
    }

    @Test
    void ignoresSimilarlyNamedArguments() {
        assertSize(resolve("--widthX", "1280", "--fullscreenWidth", "1920"), CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void handlesMissingArguments() {
        assertSize(EarlyWindowLaunchSize.resolve(null, CONFIG_WIDTH, CONFIG_HEIGHT, false, NO_OVERRIDE, NO_OVERRIDE), CONFIG_WIDTH, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
        assertSize(resolve(null, "--width", "1280", null), 1280, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void lastSizeArgumentWins() {
        assertSize(resolve("--width", "1280", "--width", "1600"), 1600, CONFIG_HEIGHT, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void maximizesWhenEnabledInFmlConfig() {
        assertTrue(EarlyWindowLaunchSize.resolve(new String[0], CONFIG_WIDTH, CONFIG_HEIGHT, true, NO_OVERRIDE, NO_OVERRIDE).maximized());
    }

    @Test
    void maximizesWithMaximizedArgument() {
        EarlyWindowLaunchSize size = resolve("--width", "1280", "--earlywindow.maximized", "--height", "720");
        assertTrue(size.maximized());
        assertSize(size, 1280, 720, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void drippyWindowSizeOverrideWinsOverArgumentsAndFmlConfig() {
        String[] arguments = {"--width", "1280", "--height", "720"};
        EarlyWindowLaunchSize size = EarlyWindowLaunchSize.resolve(arguments, CONFIG_WIDTH, CONFIG_HEIGHT, false, 1000, 600);
        assertSize(size, 1000, 600, 1000, 600);
    }

    @Test
    void drippyWindowSizeOverrideWorksPerDimension() {
        String[] arguments = {"--width", "1280", "--height", "720"};
        EarlyWindowLaunchSize size = EarlyWindowLaunchSize.resolve(arguments, CONFIG_WIDTH, CONFIG_HEIGHT, false, 1000, NO_OVERRIDE);
        assertSize(size, 1000, 720, 1000, CONFIG_HEIGHT);
    }

    @Test
    void drippyWindowSizeOverrideKeepsMaximizeOption() {
        assertTrue(EarlyWindowLaunchSize.resolve(new String[0], CONFIG_WIDTH, CONFIG_HEIGHT, true, 1000, 600).maximized());
    }

    @Test
    void ignoresNonPositiveDrippyWindowSizeOverride() {
        String[] arguments = {"--width", "1280", "--height", "720"};
        assertSize(EarlyWindowLaunchSize.resolve(arguments, CONFIG_WIDTH, CONFIG_HEIGHT, false, 0, -5), 1280, 720, CONFIG_WIDTH, CONFIG_HEIGHT);
    }

    @Test
    void keepsSizeAboveZeroForBrokenFmlConfig() {
        assertSize(EarlyWindowLaunchSize.resolve(new String[0], 0, -10, false, NO_OVERRIDE, NO_OVERRIDE), 1, 1, 1, 1);
    }

}
