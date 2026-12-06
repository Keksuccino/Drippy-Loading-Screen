package de.keksuccino.drippyloadingscreen.earlyshared.util;

/**
 * Minecraft's GUI scale. The early window lays everything out in GUI pixels like Minecraft's own screens, so it uses the exact math of
 * Minecraft's {@code Window#calculateScale} and {@code Window#setGuiScale}. That way the early window looks the same as the loading screen
 * Minecraft shows after it, and stays as "chunky" as the rest of the game.
 */
public final class EarlyLoadingGuiScale {

    /** The "Auto" value of Minecraft's GUI scale option. */
    public static final int AUTO = 0;

    private EarlyLoadingGuiScale() {
    }

    /**
     * The GUI scale Minecraft uses for a framebuffer of the given size.
     *
     * @param maxScale Minecraft's GUI scale option, {@link #AUTO} for the biggest scale that fits.
     * @param enforceUnicode Minecraft's "Force Unicode Font" option, which only allows even scales.
     */
    public static int calculate(int framebufferWidth, int framebufferHeight, int maxScale, boolean enforceUnicode) {
        int scale = 1;
        while (scale != maxScale && scale < framebufferWidth && scale < framebufferHeight && framebufferWidth / (scale + 1) >= 320 && framebufferHeight / (scale + 1) >= 240) {
            scale++;
        }
        if (enforceUnicode && scale % 2 != 0) {
            scale++;
        }
        return scale;
    }

    /** The size in GUI pixels of a framebuffer side, rounded up like Minecraft does it. */
    public static int scaledSize(int framebufferSize, int scale) {
        return (int) Math.ceil((double) Math.max(1, framebufferSize) / Math.max(1, scale));
    }

}
