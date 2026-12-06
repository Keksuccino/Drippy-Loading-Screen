package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

/**
 * Keeps track of which frame of an animation shows at which time. The animation starts with its first frame at the first {@link #update(long)} and
 * either loops forever or stops at its last frame after its loop limit.
 */
final class AnimationPlayback {

    private final long[] frameDurationsNanos;
    private final int loopLimit;
    private boolean started;
    private long frameStartedAtNanos;
    private int frameIndex;
    private int play;
    private boolean finished;

    /**
     * @param frameDurationsNanos How long each frame shows. All durations have to be more than 0.
     * @param loopLimit How often the animation plays before it stops at its last frame, or 0 to loop forever.
     */
    AnimationPlayback(long[] frameDurationsNanos, int loopLimit) {
        this.frameDurationsNanos = frameDurationsNanos;
        this.loopLimit = loopLimit;
    }

    /**
     * Advances the animation to the given time. Frames whose time passed completely get skipped.
     */
    void update(long nowNanos) {
        if (!this.started) {
            this.started = true;
            this.frameStartedAtNanos = nowNanos;
            return;
        }
        long duration = this.frameDurationsNanos[this.frameIndex];
        while (!this.finished && (nowNanos - this.frameStartedAtNanos) >= duration) {
            this.frameStartedAtNanos += duration;
            advanceFrame();
            duration = this.frameDurationsNanos[this.frameIndex];
        }
    }

    private void advanceFrame() {
        this.frameIndex++;
        if (this.frameIndex < this.frameDurationsNanos.length) {
            return;
        }
        if (this.loopLimit > 0 && this.play + 1 >= this.loopLimit) {
            this.finished = true;
            this.frameIndex = this.frameDurationsNanos.length - 1;
            return;
        }
        this.play++;
        this.frameIndex = 0;
    }

    int frameIndex() {
        return this.frameIndex;
    }

    /**
     * The number of the current play, starting at 0 and counting up every time the animation starts over.
     */
    int play() {
        return this.play;
    }

    /**
     * If the animation reached the end of its last play, so it keeps showing its last frame.
     */
    boolean isFinished() {
        return this.finished;
    }

}
