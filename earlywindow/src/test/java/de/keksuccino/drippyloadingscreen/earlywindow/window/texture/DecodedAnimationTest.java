package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import net.ellerton.japng.Png;
import net.ellerton.japng.argb8888.Argb8888Bitmap;
import net.ellerton.japng.chunks.PngFrameControl;
import net.ellerton.japng.error.PngException;
import org.junit.jupiter.api.Test;

class DecodedAnimationTest {

    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int HALF_BLUE = 0x800000FF;

    private static DecodedAnimation decode(byte[] apng) throws PngException {
        return DecodedAnimation.fromSequence(Png.readArgb8888BitmapSequence(new ByteArrayInputStream(apng)));
    }

    @Test
    void defaultImageBeforeFirstFrameControlIsTheFirstFrame() throws PngException {
        byte[] apng = new TestPngWriter(2, 2).animationControl(2, 3)
                .frameControl(2, 2, 0, 0, 0, 0, DecodedAnimation.DISPOSE_OP_BACKGROUND, DecodedAnimation.BLEND_OP_SOURCE).imageData(2, new int[]{RED, RED, RED, RED})
                .frameControl(1, 1, 1, 1, 50, 1000, DecodedAnimation.DISPOSE_OP_PREVIOUS, DecodedAnimation.BLEND_OP_OVER).frameData(1, new int[]{HALF_BLUE})
                .finish();
        DecodedAnimation animation = decode(apng);

        assertEquals(2, animation.width());
        assertEquals(2, animation.height());
        assertEquals(2, animation.frameCount());
        assertEquals(3, animation.loopLimit());
        DecodedAnimation.Frame first = animation.frame(0);
        assertArrayEquals(new int[]{RED, RED, RED, RED}, first.pixels());
        assertEquals(DecodedAnimation.DISPOSE_OP_BACKGROUND, first.disposeOp());
        assertEquals(DecodedAnimation.BLEND_OP_SOURCE, first.blendOp());
        DecodedAnimation.Frame second = animation.frame(1);
        assertEquals(1, second.x());
        assertEquals(1, second.y());
        assertEquals(1, second.width());
        assertEquals(1, second.height());
        assertEquals(HALF_BLUE, second.pixels()[0]);
        assertEquals(DecodedAnimation.DISPOSE_OP_PREVIOUS, second.disposeOp());
        assertEquals(DecodedAnimation.BLEND_OP_OVER, second.blendOp());
        // A delay of 0 shows the frame for the default duration
        assertArrayEquals(new long[]{DecodedAnimation.DEFAULT_FRAME_DURATION_NANOS, 50_000_000L}, animation.frameDurationsNanos());
    }

    @Test
    void defaultImageBeforeTheAnimationIsNoFrame() throws PngException {
        byte[] apng = new TestPngWriter(1, 1).animationControl(2, 0)
                .imageData(1, new int[]{RED})
                .frameControl(1, 1, 0, 0, 1, 10, 0, 0).frameData(1, new int[]{GREEN})
                .frameControl(1, 1, 0, 0, 1, 10, 0, 0).frameData(1, new int[]{HALF_BLUE})
                .finish();
        DecodedAnimation animation = decode(apng);

        assertEquals(2, animation.frameCount());
        assertEquals(GREEN, animation.frame(0).pixels()[0]);
        assertEquals(HALF_BLUE, animation.frame(1).pixels()[0]);
        assertEquals(0, animation.loopLimit());
        assertArrayEquals(new long[]{100_000_000L, 100_000_000L}, animation.frameDurationsNanos());
    }

    @Test
    void pngWithoutAnimationFramesIsNoAnimation() throws PngException {
        assertNull(decode(new TestPngWriter(1, 1).imageData(1, new int[]{RED}).finish()));
    }

    @Test
    void framesGetClippedToTheCanvas() {
        Argb8888Bitmap bitmap = new Argb8888Bitmap(4, 3);
        PngFrameControl control = new PngFrameControl(0, 4, 3, 6, 9, (short) 0, (short) 0, (byte) 0, (byte) 0);
        DecodedAnimation.Frame frame = DecodedAnimation.Frame.of(control, bitmap, 8, 10);

        assertEquals(6, frame.x());
        assertEquals(9, frame.y());
        assertEquals(2, frame.width());
        assertEquals(1, frame.height());
        // Rows of the frame pixels keep their full length
        assertEquals(4, frame.stride());
    }

}
