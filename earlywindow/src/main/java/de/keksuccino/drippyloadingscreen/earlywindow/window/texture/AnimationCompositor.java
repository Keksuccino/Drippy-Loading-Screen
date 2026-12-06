package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.util.Arrays;

/**
 * Composes the frames of an animation onto one canvas of ARGB pixels, as the APNG specification says: every play starts on a fully transparent canvas,
 * the previous frame disposes its region (keep, clear or revert) before the next frame gets composed, and frames either replace their region or get
 * alpha-composited over it.<br>
 * The compositor keeps track of the canvas region that changed since {@link #clearChangedRegion()}, so only that region needs to get uploaded.
 */
final class AnimationCompositor {

    private final DecodedAnimation animation;
    private final int canvasWidth;
    private final int canvasHeight;
    private final int[] canvas;
    /** What the region of the last composed frame showed before, if that frame gets disposed with {@link DecodedAnimation#DISPOSE_OP_PREVIOUS}. */
    private int[] savedRegion;
    private int composedPlay = -1;
    private int composedFrame = -1;
    private DecodedAnimation.Frame pendingDisposeFrame;
    private int pendingDisposeOp = DecodedAnimation.DISPOSE_OP_NONE;
    private int changedMinX;
    private int changedMinY;
    private int changedMaxX;
    private int changedMaxY;

    AnimationCompositor(DecodedAnimation animation) {
        this.animation = animation;
        this.canvasWidth = animation.width();
        this.canvasHeight = animation.height();
        this.canvas = new int[this.canvasWidth * this.canvasHeight];
        clearChangedRegion();
    }

    /**
     * Brings the canvas to the given frame of the given play. Frames between the composed frame and the given frame get composed too, because frames
     * build on each other. A new play starts again from the first frame on a transparent canvas.
     *
     * @param play The number of the play, counting up every time the animation starts over.
     * @return If the canvas changed.
     */
    boolean composeTo(int play, int frameIndex) {
        if (play == this.composedPlay && frameIndex == this.composedFrame) {
            return false;
        }
        int nextFrame = this.composedFrame + 1;
        if (play != this.composedPlay || frameIndex < this.composedFrame) {
            if (this.composedFrame >= 0) {
                Arrays.fill(this.canvas, 0);
            }
            this.pendingDisposeOp = DecodedAnimation.DISPOSE_OP_NONE;
            markChanged(0, 0, this.canvasWidth, this.canvasHeight);
            nextFrame = 0;
        }
        for (int i = nextFrame; i <= frameIndex; i++) {
            composeFrame(i);
        }
        this.composedPlay = play;
        this.composedFrame = frameIndex;
        return hasChangedRegion();
    }

    /**
     * The ARGB pixels of the canvas, row by row from the top.
     */
    int[] canvas() {
        return this.canvas;
    }

    int canvasWidth() {
        return this.canvasWidth;
    }

    boolean hasChangedRegion() {
        return this.changedMaxX > this.changedMinX && this.changedMaxY > this.changedMinY;
    }

    int changedX() {
        return this.changedMinX;
    }

    int changedY() {
        return this.changedMinY;
    }

    int changedWidth() {
        return Math.max(0, this.changedMaxX - this.changedMinX);
    }

    int changedHeight() {
        return Math.max(0, this.changedMaxY - this.changedMinY);
    }

    void clearChangedRegion() {
        this.changedMinX = Integer.MAX_VALUE;
        this.changedMinY = Integer.MAX_VALUE;
        this.changedMaxX = Integer.MIN_VALUE;
        this.changedMaxY = Integer.MIN_VALUE;
    }

    private void composeFrame(int index) {
        DecodedAnimation.Frame frame = this.animation.frame(index);
        applyPendingDispose();
        int disposeOp = frame.disposeOp();
        // Reverting the first frame clears it, because the canvas was transparent before it (APNG specification)
        if (index == 0 && disposeOp == DecodedAnimation.DISPOSE_OP_PREVIOUS) {
            disposeOp = DecodedAnimation.DISPOSE_OP_BACKGROUND;
        }
        if (disposeOp == DecodedAnimation.DISPOSE_OP_PREVIOUS) {
            saveRegion(frame);
        }
        drawFrame(frame);
        markChanged(frame.x(), frame.y(), frame.width(), frame.height());
        this.pendingDisposeFrame = frame;
        this.pendingDisposeOp = disposeOp;
    }

    private void drawFrame(DecodedAnimation.Frame frame) {
        int[] source = frame.pixels();
        boolean blendOver = frame.blendOp() == DecodedAnimation.BLEND_OP_OVER;
        for (int row = 0; row < frame.height(); row++) {
            int sourceIndex = row * frame.stride();
            int targetIndex = (frame.y() + row) * this.canvasWidth + frame.x();
            if (!blendOver) {
                System.arraycopy(source, sourceIndex, this.canvas, targetIndex, frame.width());
                continue;
            }
            for (int column = 0; column < frame.width(); column++) {
                this.canvas[targetIndex + column] = blendOver(source[sourceIndex + column], this.canvas[targetIndex + column]);
            }
        }
    }

    private void applyPendingDispose() {
        DecodedAnimation.Frame frame = this.pendingDisposeFrame;
        if (frame == null || this.pendingDisposeOp == DecodedAnimation.DISPOSE_OP_NONE) {
            return;
        }
        for (int row = 0; row < frame.height(); row++) {
            int targetIndex = (frame.y() + row) * this.canvasWidth + frame.x();
            if (this.pendingDisposeOp == DecodedAnimation.DISPOSE_OP_BACKGROUND) {
                Arrays.fill(this.canvas, targetIndex, targetIndex + frame.width(), 0);
            } else if (this.pendingDisposeOp == DecodedAnimation.DISPOSE_OP_PREVIOUS) {
                System.arraycopy(this.savedRegion, row * frame.width(), this.canvas, targetIndex, frame.width());
            }
        }
        markChanged(frame.x(), frame.y(), frame.width(), frame.height());
        this.pendingDisposeOp = DecodedAnimation.DISPOSE_OP_NONE;
    }

    private void saveRegion(DecodedAnimation.Frame frame) {
        int size = frame.width() * frame.height();
        if (this.savedRegion == null || this.savedRegion.length < size) {
            this.savedRegion = new int[size];
        }
        for (int row = 0; row < frame.height(); row++) {
            System.arraycopy(this.canvas, (frame.y() + row) * this.canvasWidth + frame.x(), this.savedRegion, row * frame.width(), frame.width());
        }
    }

    private void markChanged(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        this.changedMinX = Math.min(this.changedMinX, x);
        this.changedMinY = Math.min(this.changedMinY, y);
        this.changedMaxX = Math.max(this.changedMaxX, x + width);
        this.changedMaxY = Math.max(this.changedMaxY, y + height);
    }

    /**
     * Composites a straight-alpha ARGB source pixel over a straight-alpha ARGB destination pixel, with the formulas of the APNG specification, rounded
     * to the nearest value.
     */
    static int blendOver(int source, int destination) {
        int sourceAlpha = source >>> 24;
        if (sourceAlpha == 255) {
            return source;
        }
        if (sourceAlpha == 0) {
            return destination;
        }
        int destinationAlpha = destination >>> 24;
        if (destinationAlpha == 0) {
            return source;
        }
        // All weights are scaled by 255 * 255, so the math stays in integers
        int sourceWeight = sourceAlpha * 255;
        int destinationWeight = destinationAlpha * (255 - sourceAlpha);
        int totalWeight = sourceWeight + destinationWeight;
        int half = totalWeight >>> 1;
        int red = (((source >>> 16) & 0xFF) * sourceWeight + ((destination >>> 16) & 0xFF) * destinationWeight + half) / totalWeight;
        int green = (((source >>> 8) & 0xFF) * sourceWeight + ((destination >>> 8) & 0xFF) * destinationWeight + half) / totalWeight;
        int blue = ((source & 0xFF) * sourceWeight + (destination & 0xFF) * destinationWeight + half) / totalWeight;
        int alpha = (totalWeight + 127) / 255;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

}
