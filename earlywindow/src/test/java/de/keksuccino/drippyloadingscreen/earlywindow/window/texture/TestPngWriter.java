package de.keksuccino.drippyloadingscreen.earlywindow.window.texture;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/**
 * Writes valid 8-bit RGBA PNG and APNG files chunk by chunk, so tests can build exactly the chunk layout they need.
 */
final class TestPngWriter {

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private int sequenceNumber;

    TestPngWriter(int width, int height) {
        this.out.writeBytes(SIGNATURE);
        chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 8).put((byte) 6).put((byte) 0).put((byte) 0).put((byte) 0).array());
    }

    TestPngWriter animationControl(int frameCount, int playCount) {
        return chunk("acTL", ByteBuffer.allocate(8).putInt(frameCount).putInt(playCount).array());
    }

    TestPngWriter frameControl(int width, int height, int x, int y, int delayNumerator, int delayDenominator, int disposeOp, int blendOp) {
        ByteBuffer data = ByteBuffer.allocate(26).putInt(this.sequenceNumber++).putInt(width).putInt(height).putInt(x).putInt(y)
                .putShort((short) delayNumerator).putShort((short) delayDenominator).put((byte) disposeOp).put((byte) blendOp);
        return chunk("fcTL", data.array());
    }

    /**
     * @param argb The pixels of the image, row by row.
     */
    TestPngWriter imageData(int width, int[] argb) {
        return chunk("IDAT", compress(width, argb));
    }

    /**
     * @param argb The pixels of the frame, row by row.
     */
    TestPngWriter frameData(int width, int[] argb) {
        byte[] compressed = compress(width, argb);
        return chunk("fdAT", ByteBuffer.allocate(4 + compressed.length).putInt(this.sequenceNumber++).put(compressed).array());
    }

    TestPngWriter chunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        this.out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
        this.out.writeBytes(typeBytes);
        this.out.writeBytes(data);
        this.out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        return this;
    }

    byte[] finish() {
        chunk("IEND", new byte[0]);
        return this.out.toByteArray();
    }

    /**
     * Writes the bytes without an IEND chunk, like a file that got cut off.
     */
    byte[] unfinished() {
        return this.out.toByteArray();
    }

    private static byte[] compress(int width, int[] argb) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        for (int i = 0; i < argb.length; i++) {
            if (i % width == 0) {
                // Filter type "none" at the start of every row
                raw.write(0);
            }
            raw.write(argb[i] >>> 16);
            raw.write(argb[i] >>> 8);
            raw.write(argb[i]);
            raw.write(argb[i] >>> 24);
        }
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(compressed)) {
            deflater.write(raw.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        return compressed.toByteArray();
    }

}
