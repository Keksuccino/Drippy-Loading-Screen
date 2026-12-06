package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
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
        assertEquals("43%", EarlyLoadingText.formatProgressText("{progress}%", 0.426f, StartupStatus.UNKNOWN));
        assertEquals("100 / 100", EarlyLoadingText.formatProgressText("{progress} / {progress}", 1.0f, StartupStatus.UNKNOWN));
        assertEquals("0%", EarlyLoadingText.formatProgressText("{progress}%", -0.5f, StartupStatus.UNKNOWN));
        assertEquals("100%", EarlyLoadingText.formatProgressText("{progress}%", 7.0f, StartupStatus.UNKNOWN));
        assertEquals("Loading", EarlyLoadingText.formatProgressText("Loading", 0.5f, StartupStatus.UNKNOWN));
        assertEquals("", EarlyLoadingText.formatProgressText(null, 0.5f, StartupStatus.UNKNOWN));
    }

    @Test
    void replacesThePlaceholdersOfTheLoadingPhase() {
        StartupStatus status = new StartupStatus(0.3f, "Mod Construction", 12, 40, 9);
        assertEquals("Mod Construction 12/40 9s", EarlyLoadingText.formatProgressText("{phase} {step}/{steps} {eta}", 0.3f, status));
        assertEquals("? ?/? ?", EarlyLoadingText.formatProgressText("{phase} {step}/{steps} {eta}", 0.3f, StartupStatus.UNKNOWN), "unknown values");
    }

    @Test
    void formatsTheRemainingTime() {
        assertEquals("?", EarlyLoadingText.formatEta(-1));
        assertEquals("0s", EarlyLoadingText.formatEta(0));
        assertEquals("59s", EarlyLoadingText.formatEta(59));
        assertEquals("1m 00s", EarlyLoadingText.formatEta(60));
        assertEquals("12m 05s", EarlyLoadingText.formatEta(725));
    }

    @Test
    void fadesOutOldLoggerLines() {
        assertEquals(1.0f, EarlyLoadingText.loggerLineOpacity(0, 0));
        assertEquals(0.0f, EarlyLoadingText.loggerLineOpacity(60_000, 0));
        assertTrue(EarlyLoadingText.loggerLineOpacity(3000, 5) < EarlyLoadingText.loggerLineOpacity(3000, 0), "older lines fade out faster");
    }

}
