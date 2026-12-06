package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The latest messages of the mod loader for the logger overlay.<br>
 * The mod loader only ever hands out its two newest messages, so the early window offers them to this history every frame to show more lines.
 */
public final class EarlyLoadingLoggerHistory {

    private final int capacity;
    /** Oldest first. */
    private final List<Entry> entries;

    public EarlyLoadingLoggerHistory(int capacity) {
        this.capacity = Math.max(1, capacity);
        this.entries = new ArrayList<>(this.capacity + 1);
    }

    /**
     * Adds a message, unless the history already has it.
     *
     * @param message The message object of the mod loader, which stays the same object every time the mod loader hands the message out.
     *                Messages can have the same text and their timestamps are only known roughly, so this identifies them.
     * @param timestampNanos When the mod loader created the message, in {@link System#nanoTime()} time.
     */
    public void offer(@NotNull Object message, @NotNull String text, long timestampNanos) {
        int insertAt = this.entries.size();
        for (int i = this.entries.size() - 1; i >= 0; i--) {
            Entry entry = this.entries.get(i);
            if (entry.message() == message) {
                return;
            }
            if (entry.timestampNanos() > timestampNanos) {
                insertAt = i;
            }
        }
        this.entries.add(insertAt, new Entry(message, text, timestampNanos));
        if (this.entries.size() > this.capacity) {
            this.entries.remove(0);
        }
    }

    /**
     * Fills the list with the messages of the history, the newest first.
     */
    public void collect(long nowNanos, @NotNull List<LoggerMessage> out) {
        out.clear();
        for (int i = this.entries.size() - 1; i >= 0; i--) {
            Entry entry = this.entries.get(i);
            out.add(new LoggerMessage(entry.text(), (int) Math.min(Integer.MAX_VALUE, Math.max(0L, (nowNanos - entry.timestampNanos()) / 1_000_000L))));
        }
    }

    private record Entry(Object message, String text, long timestampNanos) {
    }

}
