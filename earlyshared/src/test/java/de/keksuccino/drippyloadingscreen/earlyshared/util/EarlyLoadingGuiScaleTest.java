package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EarlyLoadingGuiScaleTest {

    @Test
    void autoScaleIsTheBiggestThatFits320x240GuiPixels() {
        assertEquals(2, EarlyLoadingGuiScale.calculate(854, 480, EarlyLoadingGuiScale.AUTO, false));
        assertEquals(4, EarlyLoadingGuiScale.calculate(1708, 960, EarlyLoadingGuiScale.AUTO, false));
        assertEquals(4, EarlyLoadingGuiScale.calculate(1920, 1080, EarlyLoadingGuiScale.AUTO, false));
        assertEquals(9, EarlyLoadingGuiScale.calculate(3840, 2160, EarlyLoadingGuiScale.AUTO, false), "Minecraft has no upper limit for the auto scale");
        assertEquals(1, EarlyLoadingGuiScale.calculate(300, 200, EarlyLoadingGuiScale.AUTO, false));
    }

    @Test
    void configuredScaleIsTheMaximum() {
        assertEquals(2, EarlyLoadingGuiScale.calculate(1920, 1080, 2, false));
        assertEquals(2, EarlyLoadingGuiScale.calculate(854, 480, 6, false), "a scale that doesn't fit falls back to the biggest that fits");
    }

    @Test
    void forcedUnicodeFontOnlyAllowsEvenScales() {
        assertEquals(4, EarlyLoadingGuiScale.calculate(1280, 720, 3, true));
        assertEquals(2, EarlyLoadingGuiScale.calculate(854, 480, EarlyLoadingGuiScale.AUTO, true));
    }

    @Test
    void scaledSizesRoundUpLikeMinecraft() {
        assertEquals(427, EarlyLoadingGuiScale.scaledSize(1708, 4));
        assertEquals(428, EarlyLoadingGuiScale.scaledSize(1709, 4));
        assertEquals(1, EarlyLoadingGuiScale.scaledSize(0, 4));
    }

}
