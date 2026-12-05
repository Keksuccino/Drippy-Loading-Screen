package de.keksuccino.drippyloadingscreen.earlyshared.options;

import org.jetbrains.annotations.NotNull;

/**
 * The window corners the watermark images of the early window are anchored to.
 */
public enum WatermarkCorner {

    TOP_LEFT("top_left", false, false),
    TOP_RIGHT("top_right", true, false),
    BOTTOM_LEFT("bottom_left", false, true),
    BOTTOM_RIGHT("bottom_right", true, true);

    private final String optionKey;
    private final boolean right;
    private final boolean bottom;

    WatermarkCorner(@NotNull String optionKey, boolean right, boolean bottom) {
        this.optionKey = optionKey;
        this.right = right;
        this.bottom = bottom;
    }

    /** The name of the corner in option keys, like {@code early_loading_top_left_watermark_width}. */
    @NotNull
    public String optionKey() {
        return this.optionKey;
    }

    public boolean isRight() {
        return this.right;
    }

    public boolean isBottom() {
        return this.bottom;
    }

}
