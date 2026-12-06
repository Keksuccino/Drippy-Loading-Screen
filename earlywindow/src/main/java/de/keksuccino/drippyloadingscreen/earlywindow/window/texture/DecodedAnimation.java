package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.util.ArrayList;
import java.util.List;
import net.ellerton.japng.argb8888.Argb8888Bitmap;
import net.ellerton.japng.argb8888.Argb8888BitmapSequence;
import net.ellerton.japng.chunks.PngAnimationControl;
import net.ellerton.japng.chunks.PngFrameControl;

/**
 * The frames of an APNG, as decoded by japng: every frame has its own ARGB pixels for its own region of the canvas.
 * Animated textures compose the frames on the CPU while they play, see {@link AnimationCompositor}.
 */
public final class DecodedAnimation implements DecodedTexture {

    static final int DISPOSE_OP_NONE = 0;
    static final int DISPOSE_OP_BACKGROUND = 1;
    static final int DISPOSE_OP_PREVIOUS = 2;
    static final int BLEND_OP_SOURCE = 0;
    static final int BLEND_OP_OVER = 1;
    /** Frames without a delay show for this long. */
    static final long DEFAULT_FRAME_DURATION_NANOS = 100_000_000L;

    private final int width;
    private final int height;
    private final Frame[] frames;
    private final int loopLimit;

    /**
     * @param loopLimit How often the animation plays before it stops at its last frame, or 0 to loop forever.
     */
    DecodedAnimation(int width, int height, Frame[] frames, int loopLimit) {
        this.width = width;
        this.height = height;
        this.frames = frames;
        this.loopLimit = loopLimit;
    }

    /**
     * Takes the animation frames of the sequence. A default image that comes before the first frame control isn't part of the animation, as the APNG
     * specification says, so it gets skipped.
     *
     * @return The animation, or {@code null} if the sequence has no animation frames.
     */
    static DecodedAnimation fromSequence(Argb8888BitmapSequence sequence) {
        List<Argb8888BitmapSequence.Frame> sourceFrames = sequence.getAnimationFrames();
        if (sourceFrames == null || sourceFrames.isEmpty()) {
            return null;
        }
        int width = Math.max(1, sequence.header.width);
        int height = Math.max(1, sequence.header.height);
        List<Frame> frames = new ArrayList<>(sourceFrames.size());
        for (Argb8888BitmapSequence.Frame frame : sourceFrames) {
            if (frame.control != null && frame.bitmap != null) {
                frames.add(Frame.of(frame.control, frame.bitmap, width, height));
            }
        }
        if (frames.isEmpty()) {
            return null;
        }
        PngAnimationControl control = sequence.getAnimationControl();
        int loopLimit = (control == null || control.loopForever()) ? 0 : Math.max(1, control.numPlays);
        return new DecodedAnimation(width, height, frames.toArray(Frame[]::new), loopLimit);
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    int frameCount() {
        return this.frames.length;
    }

    Frame frame(int index) {
        return this.frames[index];
    }

    long[] frameDurationsNanos() {
        long[] durations = new long[this.frames.length];
        for (int i = 0; i < durations.length; i++) {
            durations[i] = this.frames[i].durationNanos();
        }
        return durations;
    }

    /**
     * How often the animation plays before it stops at its last frame, or 0 if it loops forever.
     */
    int loopLimit() {
        return this.loopLimit;
    }

    /**
     * Frees nothing, because the frames live on the Java heap and animated textures keep composing their frames from them.
     */
    @Override
    public void close() {
    }

    /**
     * A frame of the animation, clipped to the canvas.
     *
     * @param pixels ARGB pixels of the frame, row by row, with {@code stride} pixels per row.
     * @param durationNanos How long the frame shows, always more than 0.
     */
    record Frame(int[] pixels, int stride, int x, int y, int width, int height, int disposeOp, int blendOp, long durationNanos) {

        static Frame of(PngFrameControl control, Argb8888Bitmap bitmap, int canvasWidth, int canvasHeight) {
            int x = Math.max(0, Math.min(control.xOffset, canvasWidth - 1));
            int y = Math.max(0, Math.min(control.yOffset, canvasHeight - 1));
            int width = Math.max(0, Math.min(Math.min(bitmap.getWidth(), control.width), canvasWidth - x));
            int height = Math.max(0, Math.min(Math.min(bitmap.getHeight(), control.height), canvasHeight - y));
            int delayMillis = control.getDelayMilliseconds();
            long durationNanos = (delayMillis > 0) ? delayMillis * 1_000_000L : DEFAULT_FRAME_DURATION_NANOS;
            return new Frame(bitmap.getPixelArray(), bitmap.getWidth(), x, y, width, height, control.disposeOp, control.blendOp, durationNanos);
        }

    }

}
