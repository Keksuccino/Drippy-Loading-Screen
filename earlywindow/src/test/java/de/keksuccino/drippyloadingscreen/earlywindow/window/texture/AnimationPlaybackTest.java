package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AnimationPlaybackTest {

    private static final long START = 5_000_000_000L;
    private static final long[] DURATIONS = {100L, 200L, 300L};

    private static void assertFrame(AnimationPlayback playback, int play, int frameIndex) {
        assertEquals(play, playback.play());
        assertEquals(frameIndex, playback.frameIndex());
    }

    @Test
    void startsWithTheFirstFrameAtTheFirstUpdate() {
        AnimationPlayback playback = new AnimationPlayback(DURATIONS, 0);

        playback.update(START);
        assertFrame(playback, 0, 0);
        playback.update(START + 99L);
        assertFrame(playback, 0, 0);
        playback.update(START + 100L);
        assertFrame(playback, 0, 1);
        playback.update(START + 299L);
        assertFrame(playback, 0, 1);
        playback.update(START + 300L);
        assertFrame(playback, 0, 2);
    }

    @Test
    void skipsFramesWhoseTimePassed() {
        AnimationPlayback playback = new AnimationPlayback(DURATIONS, 0);
        playback.update(START);

        playback.update(START + 350L);

        assertFrame(playback, 0, 2);
    }

    @Test
    void loopsForeverWithoutLoopLimit() {
        AnimationPlayback playback = new AnimationPlayback(DURATIONS, 0);
        playback.update(START);

        playback.update(START + 600L);
        assertFrame(playback, 1, 0);
        // Two more full plays and one frame later
        playback.update(START + 600L * 3 + 100L);
        assertFrame(playback, 3, 1);
        assertFalse(playback.isFinished());
    }

    @Test
    void stopsAtTheLastFrameAfterTheLoopLimit() {
        AnimationPlayback playback = new AnimationPlayback(DURATIONS, 2);
        playback.update(START);

        playback.update(START + 600L);
        assertFrame(playback, 1, 0);
        assertFalse(playback.isFinished());
        playback.update(START + 1199L);
        assertFrame(playback, 1, 2);
        assertFalse(playback.isFinished());

        playback.update(START + 1200L);
        assertFrame(playback, 1, 2);
        assertTrue(playback.isFinished());
        playback.update(START + 100_000L);
        assertFrame(playback, 1, 2);
    }

    @Test
    void singlePlayFinishesAfterItsLastFrame() {
        AnimationPlayback playback = new AnimationPlayback(DURATIONS, 1);
        playback.update(START);

        playback.update(START + 10_000L);

        assertFrame(playback, 0, 2);
        assertTrue(playback.isFinished());
    }

}
