package de.keksuccino.drippyloadingscreen.earlyshared.util;

/**
 * Math helpers of the early loading code.<br>
 * The early loading code also runs on Java 17 (Minecraft 1.20.1), so it can't use {@code Math.clamp} of Java 21.
 */
public final class EarlyLoadingMath {

    private EarlyLoadingMath() {
    }

    /** Clamps the value between min and max. Returns min if max is smaller than min. */
    public static float clamp(float value, float min, float max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

}
