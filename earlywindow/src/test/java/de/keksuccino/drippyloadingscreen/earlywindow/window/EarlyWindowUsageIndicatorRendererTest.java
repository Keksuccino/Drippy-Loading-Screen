package de.keksuccino.drippyloadingscreen.earlywindow.window;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EarlyWindowUsageIndicatorRendererTest {

    @Test
    void blendsEveryColorChannel() {
        int low = 0xFF007F00;
        int high = 0x80FF7F00;
        assertEquals(low, EarlyWindowUsageIndicatorRenderer.lerpColor(low, high, 0.0f));
        assertEquals(high, EarlyWindowUsageIndicatorRenderer.lerpColor(low, high, 1.0f));
        assertEquals(0xC0807F00, EarlyWindowUsageIndicatorRenderer.lerpColor(low, high, 0.5f));
    }

    @Test
    void clampsTheBlendProgress() {
        assertEquals(0xFF000000, EarlyWindowUsageIndicatorRenderer.lerpColor(0xFF000000, 0xFFFFFFFF, -1.0f));
        assertEquals(0xFFFFFFFF, EarlyWindowUsageIndicatorRenderer.lerpColor(0xFF000000, 0xFFFFFFFF, 2.0f));
    }

    @Test
    void replacesCharactersTheEarlyWindowFontCannotRender() {
        assertEquals("CPU: 5%", EarlyWindowUsageIndicatorRenderer.sanitizeText("CPU: 5%"));
        assertEquals("Speicher: ?ber", EarlyWindowUsageIndicatorRenderer.sanitizeText("Speicher: über"));
        assertEquals("a?b", EarlyWindowUsageIndicatorRenderer.sanitizeText("a\nb"));
        assertEquals("", EarlyWindowUsageIndicatorRenderer.sanitizeText(null));
    }

    @Test
    void limitsTheTextLength() {
        assertEquals(128, EarlyWindowUsageIndicatorRenderer.sanitizeText("x".repeat(500)).length());
    }

}
