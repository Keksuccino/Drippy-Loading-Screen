package de.keksuccino.drippyloadingscreen.earlyshared.render;

/**
 * The animated state of the early loading progress bar. The bar smoothly follows the actual progress, and runs an endless animation while the
 * progress is unknown.
 */
public final class EarlyLoadingProgress {

    private static final float FOLLOW_SPEED = 6.0f;
    private static final float INDETERMINATE_SPEED = 0.4f;

    private float displayedProgress;
    private boolean indeterminate;
    private float indeterminateOffset;

    /**
     * Moves the displayed progress towards the actual progress.
     *
     * @param progress The actual progress between 0 and 1, or a negative value if it is unknown.
     * @param deltaSeconds The time since the last update.
     */
    public void update(float progress, float deltaSeconds) {
        float delta = Math.max(0.0f, deltaSeconds);
        if (progress < 0.0f) {
            this.indeterminate = true;
            this.indeterminateOffset = (this.indeterminateOffset + delta * INDETERMINATE_SPEED) % 1.0f;
            this.displayedProgress = 0.0f;
            return;
        }
        this.indeterminate = false;
        this.indeterminateOffset = 0.0f;
        float target = Math.min(1.0f, progress);
        this.displayedProgress += (target - this.displayedProgress) * Math.min(1.0f, delta * FOLLOW_SPEED);
    }

    /** Fills the bar completely. */
    public void complete() {
        this.indeterminate = false;
        this.indeterminateOffset = 0.0f;
        this.displayedProgress = 1.0f;
    }

    /** The progress the bar shows, between 0 and 1. */
    public float displayedProgress() {
        return Math.max(0.0f, Math.min(1.0f, this.displayedProgress));
    }

    /** If the actual progress is unknown, so the bar shows its endless animation. */
    public boolean isIndeterminate() {
        return this.indeterminate;
    }

    /** Where the moving segment of the endless animation starts, between 0 and 1. */
    public float indeterminateOffset() {
        return this.indeterminateOffset;
    }

}
