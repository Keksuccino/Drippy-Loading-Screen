package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class EarlyLoadingColorsTest {

    @Test
    void parsesColorsLikeFancyMenu() {
        assertEquals(0xFFFF7F00, EarlyLoadingColors.parse("#FF7F00", 0));
        assertEquals(0x80FF7F00, EarlyLoadingColors.parse("#FF7F0080", 0), "alpha is the last byte");
        assertEquals(0xFF00FF00, EarlyLoadingColors.parse(" #00 FF 00 ", 0), "spaces get ignored");
        assertEquals(0xFF00FF00, EarlyLoadingColors.parse("00FF00", 0), "the # is optional");
        assertEquals(7, EarlyLoadingColors.parse(null, 7));
        assertEquals(7, EarlyLoadingColors.parse("#GGGGGG", 7));
        assertNull(EarlyLoadingColors.parseOrNull(""));
        assertNull(EarlyLoadingColors.parseOrNull("#12345"));
    }

    @Test
    void blendsEveryColorChannel() {
        int low = 0xFF007F00;
        int high = 0x80FF7F00;
        assertEquals(low, EarlyLoadingColors.lerp(low, high, 0.0f));
        assertEquals(high, EarlyLoadingColors.lerp(low, high, 1.0f));
        assertEquals(0xC0807F00, EarlyLoadingColors.lerp(low, high, 0.5f));
    }

    @Test
    void clampsTheBlendProgress() {
        assertEquals(0xFF000000, EarlyLoadingColors.lerp(0xFF000000, 0xFFFFFFFF, -1.0f));
        assertEquals(0xFFFFFFFF, EarlyLoadingColors.lerp(0xFF000000, 0xFFFFFFFF, 2.0f));
    }

    @Test
    void multipliesOnlyTheAlpha() {
        assertEquals(0x80123456, EarlyLoadingColors.multiplyAlpha(0xFF123456, 0.5f));
        assertEquals(0x40123456, EarlyLoadingColors.multiplyAlpha(0x80123456, 0.5f));
        assertEquals(0x00123456, EarlyLoadingColors.multiplyAlpha(0xFF123456, -1.0f));
    }

    @Test
    void scalesOnlyTheBrightness() {
        assertEquals(0x80402010, EarlyLoadingColors.scaleBrightness(0x80804020, 0.5f));
        assertEquals(0xFFFFFFFF, EarlyLoadingColors.scaleBrightness(0xFFC0C0C0, 2.0f), "channels stay in range");
    }

}
