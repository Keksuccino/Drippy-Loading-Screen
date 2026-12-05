package de.keksuccino.drippyloadingscreen.earlyshared.indicator;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.SystemUsageSampler.UsageSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The resources the early window can show usage indicators for, and how their text placeholders get resolved.
 */
public enum UsageIndicatorType {

    CPU("cpu", "CPU: {usage}%"),
    MEMORY("memory", "Memory: {used}/{max} MB ({usage}%)");

    /** Usage in percent. Supported by all indicators. */
    public static final String USAGE_PLACEHOLDER = "{usage}";
    /** Used memory in MB. Only supported by the memory indicator. */
    public static final String USED_PLACEHOLDER = "{used}";
    /** Max memory in MB. Only supported by the memory indicator. */
    public static final String MAX_PLACEHOLDER = "{max}";
    private static final String UNKNOWN_VALUE = "?";
    private static final long BYTES_PER_MEGABYTE = 1024L * 1024L;

    private final String optionKey;
    private final String defaultText;

    UsageIndicatorType(@NotNull String optionKey, @NotNull String defaultText) {
        this.optionKey = optionKey;
        this.defaultText = defaultText;
    }

    /** The name of the indicator in option keys, like {@code early_loading_cpu_indicator_width}. */
    @NotNull
    public String optionKey() {
        return this.optionKey;
    }

    @NotNull
    public String defaultText() {
        return this.defaultText;
    }

    /** Returns the usage between 0 and 1, or a negative value if unknown. */
    public float usage(@NotNull UsageSnapshot snapshot) {
        return switch (this) {
            case CPU -> snapshot.cpuLoad() < 0.0f ? -1.0f : Math.min(1.0f, snapshot.cpuLoad());
            case MEMORY -> snapshot.memoryUsage();
        };
    }

    /** Replaces the placeholders of the given text template with the values of the given snapshot. */
    @NotNull
    public String formatText(@Nullable String template, @NotNull UsageSnapshot snapshot) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        String text = template;
        if (text.contains(USAGE_PLACEHOLDER)) {
            float usage = usage(snapshot);
            text = text.replace(USAGE_PLACEHOLDER, usage < 0.0f ? UNKNOWN_VALUE : Integer.toString(Math.round(usage * 100.0f)));
        }
        if (this == MEMORY) {
            if (text.contains(USED_PLACEHOLDER)) {
                text = text.replace(USED_PLACEHOLDER, formatMegabytes(snapshot.usedMemoryBytes()));
            }
            if (text.contains(MAX_PLACEHOLDER)) {
                text = text.replace(MAX_PLACEHOLDER, formatMegabytes(snapshot.maxMemoryBytes()));
            }
        }
        return text;
    }

    private static String formatMegabytes(long bytes) {
        return bytes <= 0L ? UNKNOWN_VALUE : Long.toString(bytes / BYTES_PER_MEGABYTE);
    }

}
