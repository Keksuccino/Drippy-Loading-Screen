package de.keksuccino.drippyloadingscreen.earlywindow.window.config;

import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.UsageIndicatorType;

/**
 * Options of one usage indicator (CPU or memory) of the early loading window. Colors are ARGB ints.<br>
 * The defaults need to match the ones of the {@code early_loading_*_indicator_*} options in Drippy's {@code Options} class.
 */
public record UsageIndicatorOptions(
        boolean hidden,
        int width,
        int height,
        int offsetX,
        int offsetY,
        String backgroundTexturePath,
        String fillTexturePath,
        int frameColor,
        int lowUsageColor,
        int highUsageColor,
        int textColor,
        String text,
        float textScale
) {

    public static final int MIN_WIDTH = 16;
    public static final int MIN_HEIGHT = 4;
    public static final float MIN_TEXT_SCALE = 0.5f;
    public static final float MAX_TEXT_SCALE = 3.0f;

    public static UsageIndicatorOptions defaults(UsageIndicatorType type) {
        return switch (type) {
            case CPU -> new UsageIndicatorOptions(true, 200, 12, 110, 24, null, null, 0xFFFFFFFF, 0xFF007F00, 0xFFFF7F00, 0xFFFFFFFF, "CPU: {usage}%", 1.0f);
            case MEMORY -> new UsageIndicatorOptions(true, 200, 12, -110, 24, null, null, 0xFFFFFFFF, 0xFF007F00, 0xFFFF7F00, 0xFFFFFFFF, "Memory: {used}/{max} MB ({usage}%)", 1.0f);
        };
    }

}
