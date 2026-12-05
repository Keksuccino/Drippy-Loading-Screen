package de.keksuccino.drippyloadingscreen.earlyshared.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Text helpers of the early window.<br>
 * The early window renders text with STB Easy Font, which only supports printable ASCII characters. The editor preview sanitizes its text the same
 * way, so it shows what the early window will actually render.
 */
public final class EarlyLoadingText {

    /** The loading progress in percent. Supported by the text of the progress bar. */
    public static final String PROGRESS_PLACEHOLDER = "{progress}";
    /** Max length of the texts below the bars. */
    public static final int MAX_TEXT_LENGTH = 128;
    /** Max length of a line of the logger overlay. */
    public static final int MAX_LOG_MESSAGE_LENGTH = 256;

    private EarlyLoadingText() {
    }

    /**
     * Replaces everything the early window font can't render and limits the length of the text.
     */
    @NotNull
    public static String sanitize(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int length = Math.min(text.length(), MAX_TEXT_LENGTH);
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char ch = text.charAt(i);
            builder.append((ch < 32 || ch > 126) ? '?' : ch);
        }
        return builder.toString().strip();
    }

    /**
     * Turns a log message into a single line the early window font can render, shortened with "..." if it's too long.
     */
    @NotNull
    public static String sanitizeLogMessage(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(MAX_LOG_MESSAGE_LENGTH, trimmed.length()));
        boolean truncated = false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (builder.length() >= MAX_LOG_MESSAGE_LENGTH) {
                truncated = true;
                break;
            }
            char ch = trimmed.charAt(i);
            if (ch == '\r' || ch == '\n') {
                if (builder.length() == 0 || builder.charAt(builder.length() - 1) == ' ') {
                    continue;
                }
                builder.append(' ');
                continue;
            }
            builder.append((ch < 32 || ch > 126) ? '?' : ch);
        }
        if (truncated) {
            builder.setLength(MAX_LOG_MESSAGE_LENGTH - 3);
            builder.append("...");
        }
        return builder.toString();
    }

    /**
     * Replaces the {@link #PROGRESS_PLACEHOLDER} of the progress bar text.
     *
     * @param progress The progress between 0 and 1.
     */
    @NotNull
    public static String formatProgressText(@Nullable String template, float progress) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        if (!template.contains(PROGRESS_PLACEHOLDER)) {
            return template;
        }
        int percent = Math.round(EarlyLoadingMath.clamp(progress, 0.0f, 1.0f) * 100.0f);
        return template.replace(PROGRESS_PLACEHOLDER, Integer.toString(percent));
    }

    /**
     * The opacity of a line of the logger overlay. Lines fade out with age, and older lines fade out faster, like in the early window of the mod loader.
     *
     * @param ageMillis How old the message of the line is.
     * @param indexFromNewest 0 for the newest message, 1 for the one before it and so on.
     */
    public static float loggerLineOpacity(int ageMillis, int indexFromNewest) {
        float fade = (4000.0f - ageMillis - (indexFromNewest - 4) * 1000.0f) / 5000.0f;
        return EarlyLoadingMath.clamp(fade, 0.0f, 1.0f);
    }

}
