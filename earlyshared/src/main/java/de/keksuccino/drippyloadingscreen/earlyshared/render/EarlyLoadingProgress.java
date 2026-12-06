package de.keksuccino.drippyloadingscreen.earlyshared.render;

/**
 * The progress the early loading progress bar shows. It smoothly follows the actual progress like the bar of Minecraft's loading screen, which moves
 * 5% of the way to the actual progress every frame. This does the same per 1/60 second, so the bar moves the same at every frame rate.
 */
public final class EarlyLoadingProgress {

    private static final double VANILLA_KEEP_PER_FRAME = 0.95;
    private static final float VANILLA_FRAMES_PER_SECOND = 60.0f;

    private float displayedProgress;

    /**
     * Moves the displayed progress towards the actual progress.
     *
     * @param progress The actual progress between 0 and 1.
     * @param deltaSeconds The time since the last update.
     */
    public void update(float progress, float deltaSeconds) {
        float keep = (float) Math.pow(VANILLA_KEEP_PER_FRAME, Math.max(0.0f, deltaSeconds) * VANILLA_FRAMES_PER_SECOND);
        float target = Math.max(0.0f, Math.min(1.0f, progress));
        this.displayedProgress = Math.max(0.0f, Math.min(1.0f, this.displayedProgress * keep + target * (1.0f - keep)));
    }

    /** Fills the bar completely. */
    public void complete() {
        this.displayedProgress = 1.0f;
    }

    /** The progress the bar shows, between 0 and 1. */
    public float displayedProgress() {
        return this.displayedProgress;
    }

}
