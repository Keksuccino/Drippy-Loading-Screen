package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EarlyLoadingLoggerHistoryTest {

    private static final long MILLIS = 1_000_000L;

    @Test
    void keepsMoreMessagesThanTheModLoaderHandsOut() {
        EarlyLoadingLoggerHistory history = new EarlyLoadingLoggerHistory(6);
        Object first = new Object();
        Object second = new Object();
        // The mod loader only ever returns its two newest messages, with ages in whole milliseconds
        history.offer(first, "First", 0L);
        history.offer(second, "Second", 10 * MILLIS);
        history.offer(second, "Second", 11 * MILLIS);
        history.offer(new Object(), "Third", 20 * MILLIS);
        List<LoggerMessage> messages = new ArrayList<>();
        history.collect(30 * MILLIS, messages);
        assertEquals(List.of(new LoggerMessage("Third", 10), new LoggerMessage("Second", 20), new LoggerMessage("First", 30)), messages);
    }

    @Test
    void keepsDifferentMessagesWithTheSameText() {
        EarlyLoadingLoggerHistory history = new EarlyLoadingLoggerHistory(6);
        history.offer(new Object(), "Loading", 5 * MILLIS);
        history.offer(new Object(), "Loading", 5 * MILLIS);
        List<LoggerMessage> messages = new ArrayList<>();
        history.collect(10 * MILLIS, messages);
        assertEquals(2, messages.size());
    }

    @Test
    void dropsTheOldestMessagesWhenFull() {
        EarlyLoadingLoggerHistory history = new EarlyLoadingLoggerHistory(2);
        history.offer(new Object(), "A", 0L);
        history.offer(new Object(), "C", 20 * MILLIS);
        history.offer(new Object(), "B", 10 * MILLIS);
        List<LoggerMessage> messages = new ArrayList<>();
        history.collect(20 * MILLIS, messages);
        assertEquals(List.of(new LoggerMessage("C", 0), new LoggerMessage("B", 10)), messages);
    }

}
