package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.BLEND_OP_OVER;
import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.BLEND_OP_SOURCE;
import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.DISPOSE_OP_BACKGROUND;
import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.DISPOSE_OP_NONE;
import static de.keksuccino.drippyloadingscreen.earlywindow.window.texture.DecodedAnimation.DISPOSE_OP_PREVIOUS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class AnimationCompositorTest {

    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    private static final int CLEAR = 0x00000000;
    private static final int HALF_RED = 0x80FF0000;
    private static final long DURATION = 100_000_000L;

    /** A frame that fills its whole region with one color. */
    private static DecodedAnimation.Frame frame(int x, int y, int width, int height, int color, int disposeOp, int blendOp) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, color);
        return new DecodedAnimation.Frame(pixels, width, x, y, width, height, disposeOp, blendOp, DURATION);
    }

    private static AnimationCompositor compositor(int width, int height, DecodedAnimation.Frame... frames) {
        return new AnimationCompositor(new DecodedAnimation(width, height, frames, 0));
    }

    private static int[] filled(int size, int color) {
        int[] pixels = new int[size];
        Arrays.fill(pixels, color);
        return pixels;
    }

    private static void assertChangedRegion(AnimationCompositor compositor, int x, int y, int width, int height) {
        assertTrue(compositor.hasChangedRegion());
        assertEquals(x, compositor.changedX());
        assertEquals(y, compositor.changedY());
        assertEquals(width, compositor.changedWidth());
        assertEquals(height, compositor.changedHeight());
    }

    @Test
    void firstFrameChangesTheWholeCanvas() {
        AnimationCompositor compositor = compositor(3, 2, frame(1, 0, 1, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE));

        assertTrue(compositor.composeTo(0, 0));

        assertArrayEquals(new int[]{CLEAR, RED, CLEAR, CLEAR, CLEAR, CLEAR}, compositor.canvas());
        assertChangedRegion(compositor, 0, 0, 3, 2);
    }

    @Test
    void composingTheShownFrameAgainChangesNothing() {
        AnimationCompositor compositor = compositor(1, 1, frame(0, 0, 1, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 0);
        compositor.clearChangedRegion();

        assertFalse(compositor.composeTo(0, 0));
        assertFalse(compositor.hasChangedRegion());
    }

    @Test
    void sourceFramesReplaceTheirRegionAndOverFramesBlend() {
        AnimationCompositor compositor = compositor(2, 1,
                frame(0, 0, 2, 1, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(0, 0, 1, 1, HALF_RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 0, 1, 1, HALF_RED, DISPOSE_OP_NONE, BLEND_OP_OVER));

        compositor.composeTo(0, 2);

        assertArrayEquals(new int[]{HALF_RED, 0xFF80007F}, compositor.canvas());
    }

    @Test
    void changedRegionOnlyCoversTheNewFrame() {
        AnimationCompositor compositor = compositor(4, 4,
                frame(0, 0, 4, 4, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 2, 2, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 0);
        compositor.clearChangedRegion();

        assertTrue(compositor.composeTo(0, 1));

        assertChangedRegion(compositor, 1, 2, 2, 1);
    }

    @Test
    void backgroundDisposeClearsTheRegionBeforeTheNextFrame() {
        AnimationCompositor compositor = compositor(3, 1,
                frame(0, 0, 3, 1, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(0, 0, 1, 1, RED, DISPOSE_OP_BACKGROUND, BLEND_OP_SOURCE),
                frame(2, 0, 1, 1, GREEN, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 1);
        assertArrayEquals(new int[]{RED, BLUE, BLUE}, compositor.canvas());
        compositor.clearChangedRegion();

        compositor.composeTo(0, 2);

        assertArrayEquals(new int[]{CLEAR, BLUE, GREEN}, compositor.canvas());
        // Covers the disposed region and the new frame
        assertChangedRegion(compositor, 0, 0, 3, 1);
    }

    @Test
    void previousDisposeRevertsTheRegionBeforeTheNextFrame() {
        AnimationCompositor compositor = compositor(2, 2,
                frame(0, 0, 2, 2, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 1, 1, 1, RED, DISPOSE_OP_PREVIOUS, BLEND_OP_SOURCE),
                frame(0, 0, 1, 1, GREEN, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 1);
        assertArrayEquals(new int[]{BLUE, BLUE, BLUE, RED}, compositor.canvas());

        compositor.composeTo(0, 2);

        assertArrayEquals(new int[]{GREEN, BLUE, BLUE, BLUE}, compositor.canvas());
    }

    @Test
    void previousDisposeOfTheFirstFrameClearsIt() {
        AnimationCompositor compositor = compositor(2, 1,
                frame(0, 0, 2, 1, RED, DISPOSE_OP_PREVIOUS, BLEND_OP_SOURCE),
                frame(1, 0, 1, 1, GREEN, DISPOSE_OP_NONE, BLEND_OP_SOURCE));

        compositor.composeTo(0, 1);

        assertArrayEquals(new int[]{CLEAR, GREEN}, compositor.canvas());
    }

    @Test
    void skippedFramesStillGetComposed() {
        AnimationCompositor compositor = compositor(3, 1,
                frame(0, 0, 1, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 0, 1, 1, GREEN, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(2, 0, 1, 1, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 0);

        compositor.composeTo(0, 2);

        assertArrayEquals(new int[]{RED, GREEN, BLUE}, compositor.canvas());
    }

    @Test
    void newPlayStartsOnATransparentCanvas() {
        AnimationCompositor compositor = compositor(2, 1,
                frame(0, 0, 1, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 0, 1, 1, GREEN, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 1);
        assertArrayEquals(new int[]{RED, GREEN}, compositor.canvas());
        compositor.clearChangedRegion();

        assertTrue(compositor.composeTo(1, 0));

        assertArrayEquals(new int[]{RED, CLEAR}, compositor.canvas());
        assertChangedRegion(compositor, 0, 0, 2, 1);
    }

    @Test
    void newPlayAtALaterFrameComposesFromTheFirstFrame() {
        AnimationCompositor compositor = compositor(3, 1,
                frame(0, 0, 1, 1, RED, DISPOSE_OP_NONE, BLEND_OP_SOURCE),
                frame(1, 0, 1, 1, GREEN, DISPOSE_OP_BACKGROUND, BLEND_OP_SOURCE),
                frame(2, 0, 1, 1, BLUE, DISPOSE_OP_NONE, BLEND_OP_SOURCE));
        compositor.composeTo(0, 1);

        compositor.composeTo(1, 2);

        assertArrayEquals(new int[]{RED, CLEAR, BLUE}, compositor.canvas());
    }

    @Test
    void blendOverFollowsTheApngFormulas() {
        assertEquals(0xFF80007F, AnimationCompositor.blendOver(HALF_RED, BLUE));
        assertEquals(RED, AnimationCompositor.blendOver(RED, BLUE));
        assertEquals(BLUE, AnimationCompositor.blendOver(0x00FF0000, BLUE));
        assertEquals(HALF_RED, AnimationCompositor.blendOver(HALF_RED, CLEAR));
        // Two half transparent layers: alpha 0.5 + 0.5 * 0.5 = 0.75, and the color is weighted 2:1 towards the source
        assertEquals(0xC0AA0055, AnimationCompositor.blendOver(0x80FF0000, 0x800000FF));
    }

}
