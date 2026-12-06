package de.keksuccino.drippyloadingscreen.earlyshared.util;

import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;

/**
 * Text helpers of the early window.<br>
 * The early window renders text with the ASCII part of Minecraft's font, so it only supports printable ASCII characters. The editor preview sanitizes
 * its text the same way, so it shows what the early window will actually render.
 */
public final class EarlyLoadingText {

    /** The loading progress in percent. Supported by the text of the progress bar. */
    public static final String PROGRESS_PLACEHOLDER = "{progress}";
    /** What the mod loader is doing right now. Supported by the text of the progress bar. */
    public static final String PHASE_PLACEHOLDER = "{phase}";
    /** The finished steps of the current loading phase. Supported by the text of the progress bar. */
    public static final String STEP_PLACEHOLDER = "{step}";
    /** The steps of the current loading phase. Supported by the text of the progress bar. */
    public static final String STEPS_PLACEHOLDER = "{steps}";
    /** The estimated time until the early loading screen is done. Supported by the text of the progress bar. */
    public static final String ETA_PLACEHOLDER = "{eta}";
    /** Replaces placeholders whose value is unknown. */
    public static final String UNKNOWN_VALUE = "?";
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
     * Replaces the placeholders of the progress bar text: {@link #PROGRESS_PLACEHOLDER}, {@link #PHASE_PLACEHOLDER}, {@link #STEP_PLACEHOLDER},
     * {@link #STEPS_PLACEHOLDER} and {@link #ETA_PLACEHOLDER}. Unknown values get replaced with {@value #UNKNOWN_VALUE}.
     *
     * @param progress The progress the bar shows, between 0 and 1.
     */
    @NotNull
    public static String formatProgressText(@Nullable String template, float progress, @NotNull StartupStatus status) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        if (template.indexOf('{') < 0) {
            return template;
        }
        String text = template;
        if (text.contains(PROGRESS_PLACEHOLDER)) {
            text = text.replace(PROGRESS_PLACEHOLDER, Integer.toString(progressPercent(progress)));
        }
        if (text.contains(PHASE_PLACEHOLDER)) {
            text = text.replace(PHASE_PLACEHOLDER, status.phase().isEmpty() ? UNKNOWN_VALUE : status.phase());
        }
        if (text.contains(STEPS_PLACEHOLDER)) {
            text = text.replace(STEPS_PLACEHOLDER, (status.steps() < 0) ? UNKNOWN_VALUE : Integer.toString(status.steps()));
        }
        if (text.contains(STEP_PLACEHOLDER)) {
            text = text.replace(STEP_PLACEHOLDER, (status.step() < 0) ? UNKNOWN_VALUE : Integer.toString(status.step()));
        }
        if (text.contains(ETA_PLACEHOLDER)) {
            text = text.replace(ETA_PLACEHOLDER, formatEta(status.etaSeconds()));
        }
        return text;
    }

    /** The progress in whole percent, like the progress bar text shows it. */
    public static int progressPercent(float progress) {
        return Math.round(EarlyLoadingMath.clamp(progress, 0.0f, 1.0f) * 100.0f);
    }

    /**
     * Formats the remaining time like {@code 42s} or {@code 1m 05s}.
     *
     * @param seconds The remaining seconds, or a negative value if unknown.
     */
    @NotNull
    public static String formatEta(int seconds) {
        if (seconds < 0) {
            return UNKNOWN_VALUE;
        }
        if (seconds < 60) {
            return seconds + "s";
        }
        return String.format(Locale.ROOT, "%dm %02ds", seconds / 60, seconds % 60);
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
