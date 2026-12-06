package de.keksuccino.drippyloadingscreen.earlywindow.window;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class EarlyWindowBackendRendererTest {

    @Test
    void copiesTheRegionOfTheArgbCanvasAsRgbaBytesAtTheSamePosition() {
        int[] canvas = {
                0xFF000001, 0x80102030, 0x40AABBCC,
                0x11223344, 0xFFFFFFFF, 0x00000000
        };
        ByteBuffer target = ByteBuffer.allocate(canvas.length * 4).order(ByteOrder.LITTLE_ENDIAN);

        EarlyWindowBackendRenderer.copyArgbAsRgba(canvas, 3, 1, 0, 2, 2, target);

        assertArrayEquals(new byte[]{
                0, 0, 0, 0, 0x10, 0x20, 0x30, (byte) 0x80, (byte) 0xAA, (byte) 0xBB, (byte) 0xCC, 0x40,
                0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0, 0
        }, target.array());
        // The position stays where it was, so the buffer can get written as a whole afterward
        assertArrayEquals(new int[]{0, canvas.length * 4}, new int[]{target.position(), target.limit()});
    }

}
