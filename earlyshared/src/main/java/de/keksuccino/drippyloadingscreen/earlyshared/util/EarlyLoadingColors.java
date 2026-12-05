package de.keksuccino.drippyloadingscreen.earlyshared.util;

import org.jetbrains.annotations.Nullable;
import java.util.HexFormat;

/**
 * Helpers for the ARGB colors of the early window.
 */
public final class EarlyLoadingColors {

    /** The red background of the early window and Minecraft's loading screen. */
    public static final int MOJANG_RED = 0xFFEF323D;
    /** The background of the early window and Minecraft's loading screen when Minecraft's "Monochrome Logo" setting is on. */
    public static final int MOJANG_DARK = 0xFF000000;

    private EarlyLoadingColors() {
    }

    /**
     * Parses colors the same way FancyMenu's {@code DrawableColor} does: {@code #RRGGBB} or {@code #RRGGBBAA}, the {@code #} is optional.
     *
     * @return The color as ARGB int, or the fallback if the value is not a valid color.
     */
    public static int parse(@Nullable String raw, int fallback) {
        Integer color = parseOrNull(raw);
        return (color != null) ? color : fallback;
    }

    /**
     * Like {@link #parse(String, int)}, but returns {@code null} if the value is not a valid color.
     */
    @Nullable
    public static Integer parseOrNull(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String hex = raw.replace(" ", "");
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() != 6 && hex.length() != 8) {
            return null;
        }
        try {
            long parsed = HexFormat.fromHexDigitsToLong(hex);
            if (hex.length() == 6) {
                return (int) (0xFF000000L | parsed);
            }
            int alpha = (int) (parsed & 0xFFL);
            int rgb = (int) (parsed >>> 8);
            return (alpha << 24) | rgb;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Interpolates every ARGB channel between the two colors. */
    public static int lerp(int from, int to, float progress) {
        float t = EarlyLoadingMath.clamp(progress, 0.0f, 1.0f);
        int a = lerpChannel(from >>> 24, to >>> 24, t);
        int r = lerpChannel((from >> 16) & 0xFF, (to >> 16) & 0xFF, t);
        int g = lerpChannel((from >> 8) & 0xFF, (to >> 8) & 0xFF, t);
        int b = lerpChannel(from & 0xFF, to & 0xFF, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Multiplies the alpha of the color with the given opacity. */
    public static int multiplyAlpha(int color, float opacity) {
        int alpha = Math.round(((color >>> 24) & 0xFF) * EarlyLoadingMath.clamp(opacity, 0.0f, 1.0f));
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    /** Multiplies the RGB channels of the color with the given factor. */
    public static int scaleBrightness(int color, float factor) {
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * factor));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * factor));
        int b = Math.min(255, Math.round((color & 0xFF) * factor));
        return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static float alpha(int color) {
        return ((color >>> 24) & 0xFF) / 255.0f;
    }

    public static float red(int color) {
        return ((color >> 16) & 0xFF) / 255.0f;
    }

    public static float green(int color) {
        return ((color >> 8) & 0xFF) / 255.0f;
    }

    public static float blue(int color) {
        return (color & 0xFF) / 255.0f;
    }

    private static int lerpChannel(int from, int to, float progress) {
        return Math.round(from + (to - from) * progress);
    }

}
