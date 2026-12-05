package de.keksuccino.drippyloadingscreen.earlywindow.window.config;

/**
 * The size the early loading window opens with, resolved the same way NeoForge's own early window resolves it.
 * <ul>
 *     <li>The {@code --width} and {@code --height} program arguments win over {@code earlyWindowWidth} and {@code earlyWindowHeight} of {@code fml.toml}.
 *     Launchers pass their resolution setting through these arguments.</li>
 *     <li>The window gets maximized when the {@code --earlywindow.maximized} program argument is passed or {@code earlyWindowMaximized} is enabled in {@code fml.toml}.</li>
 *     <li>Drippy's own early loading window size options force a size, so they win over both the program arguments and {@code fml.toml}.</li>
 * </ul>
 * The reference size is the size the early loading layout is laid out for. It never follows the program arguments, so the layout scales the same way
 * for every launcher resolution, just like it does when the window gets resized or maximized.
 *
 * @param width the width the window opens with
 * @param height the height the window opens with
 * @param referenceWidth the width the early loading layout is laid out for
 * @param referenceHeight the height the early loading layout is laid out for
 * @param maximized whether the window gets maximized after opening
 */
public record EarlyWindowLaunchSize(int width, int height, int referenceWidth, int referenceHeight, boolean maximized) {

    private static final String WIDTH_ARGUMENT = "--width";
    private static final String HEIGHT_ARGUMENT = "--height";
    private static final String MAXIMIZED_ARGUMENT = "--earlywindow.maximized";
    private static final String END_OF_OPTIONS = "--";

    /**
     * @param arguments the program arguments of the game
     * @param configuredWidth {@code earlyWindowWidth} of {@code fml.toml}
     * @param configuredHeight {@code earlyWindowHeight} of {@code fml.toml}
     * @param configuredMaximized {@code earlyWindowMaximized} of {@code fml.toml}
     * @param widthOverride Drippy's early loading window width, or a value below 1 to not override the width
     * @param heightOverride Drippy's early loading window height, or a value below 1 to not override the height
     */
    public static EarlyWindowLaunchSize resolve(String[] arguments, int configuredWidth, int configuredHeight, boolean configuredMaximized, int widthOverride, int heightOverride) {
        int argumentWidth = -1;
        int argumentHeight = -1;
        boolean argumentMaximized = false;
        if (arguments != null) {
            for (int i = 0; i < arguments.length; i++) {
                String argument = arguments[i];
                if (argument == null) {
                    continue;
                }
                // Everything after "--" is a plain value, not an option (same as in NeoForge's argument parser)
                if (END_OF_OPTIONS.equals(argument)) {
                    break;
                }
                if (MAXIMIZED_ARGUMENT.equals(argument)) {
                    argumentMaximized = true;
                    continue;
                }
                String key = argument;
                String value = null;
                int separator = argument.indexOf('=');
                if (separator > 0) {
                    key = argument.substring(0, separator);
                    value = argument.substring(separator + 1);
                }
                boolean isWidth = WIDTH_ARGUMENT.equals(key);
                if (!isWidth && !HEIGHT_ARGUMENT.equals(key)) {
                    continue;
                }
                // The value is the next argument, unless that is another option (same as in NeoForge's argument parser)
                if (value == null && (i + 1) < arguments.length && arguments[i + 1] != null && !arguments[i + 1].startsWith("-")) {
                    value = arguments[++i];
                }
                int size = parsePositiveInt(value);
                if (size <= 0) {
                    continue;
                }
                if (isWidth) {
                    argumentWidth = size;
                } else {
                    argumentHeight = size;
                }
            }
        }
        int referenceWidth = (widthOverride > 0) ? widthOverride : Math.max(1, configuredWidth);
        int referenceHeight = (heightOverride > 0) ? heightOverride : Math.max(1, configuredHeight);
        int width = (widthOverride <= 0 && argumentWidth > 0) ? argumentWidth : referenceWidth;
        int height = (heightOverride <= 0 && argumentHeight > 0) ? argumentHeight : referenceHeight;
        return new EarlyWindowLaunchSize(width, height, referenceWidth, referenceHeight, configuredMaximized || argumentMaximized);
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null) {
            return -1;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return (value > 0) ? value : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

}
