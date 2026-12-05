package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EarlyLoadingTextTest {

    @Test
    void replacesCharactersTheEarlyWindowFontCannotRender() {
        assertEquals("CPU: 5%", EarlyLoadingText.sanitize("CPU: 5%"));
        assertEquals("Speicher: ?ber", EarlyLoadingText.sanitize("Speicher: über"));
        assertEquals("a?b", EarlyLoadingText.sanitize("a\nb"));
        assertEquals("", EarlyLoadingText.sanitize(null));
    }

    @Test
    void limitsTheTextLength() {
        assertEquals(EarlyLoadingText.MAX_TEXT_LENGTH, EarlyLoadingText.sanitize("x".repeat(500)).length());
    }

    @Test
    void turnsLogMessagesIntoSingleLines() {
        assertEquals("Loading mods ?", EarlyLoadingText.sanitizeLogMessage("  Loading\r\n\nmods ✓ "));
        assertEquals("", EarlyLoadingText.sanitizeLogMessage(null));
        String shortened = EarlyLoadingText.sanitizeLogMessage("y".repeat(1000));
        assertEquals(EarlyLoadingText.MAX_LOG_MESSAGE_LENGTH, shortened.length());
        assertTrue(shortened.endsWith("..."));
        assertEquals("z".repeat(EarlyLoadingText.MAX_LOG_MESSAGE_LENGTH), EarlyLoadingText.sanitizeLogMessage("z".repeat(EarlyLoadingText.MAX_LOG_MESSAGE_LENGTH)), "messages that fit stay untouched");
    }

    @Test
    void replacesTheProgressPlaceholder() {
        assertEquals("43%", EarlyLoadingText.formatProgressText("{progress}%", 0.426f));
        assertEquals("100 / 100", EarlyLoadingText.formatProgressText("{progress} / {progress}", 1.0f));
        assertEquals("0%", EarlyLoadingText.formatProgressText("{progress}%", -0.5f));
        assertEquals("100%", EarlyLoadingText.formatProgressText("{progress}%", 7.0f));
        assertEquals("Loading", EarlyLoadingText.formatProgressText("Loading", 0.5f));
        assertEquals("", EarlyLoadingText.formatProgressText(null, 0.5f));
    }

    @Test
    void fadesOutOldLoggerLines() {
        assertEquals(1.0f, EarlyLoadingText.loggerLineOpacity(0, 0));
        assertEquals(0.0f, EarlyLoadingText.loggerLineOpacity(60_000, 0));
        assertTrue(EarlyLoadingText.loggerLineOpacity(3000, 5) < EarlyLoadingText.loggerLineOpacity(3000, 0), "older lines fade out faster");
    }

}
