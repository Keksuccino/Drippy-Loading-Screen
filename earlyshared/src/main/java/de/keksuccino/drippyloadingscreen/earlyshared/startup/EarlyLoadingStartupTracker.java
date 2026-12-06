package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Estimates the overall progress of the game start for the progress bar of the early window.<br><br>
 *
 * The mod loader only reports step counts for a few of its loading phases, and most phases have no steps at all. So the tracker remembers when every
 * phase started (a milestone), and learns from the last game starts ({@link EarlyLoadingStartupProfile}) at which point of the whole start each phase
 * usually begins. The progress then moves from milestone to milestone: by the steps of the phase if it has steps, otherwise by the time the phase
 * usually takes. Without a profile (the very first start), the progress follows a time curve that slows down towards its end.<br><br>
 *
 * The progress never goes backwards. Not thread-safe, so everything has to come from the same thread.
 */
public final class EarlyLoadingStartupTracker {

    /** Share of a phase without steps that time alone can fill, so a phase that takes longer than usual doesn't run into the next one. */
    private static final float MAX_TIMED_PHASE_SHARE = 0.95f;
    private static final float FIRST_START_TIME_CONSTANT_MILLIS = 8_000.0f;
    private static final float FIRST_START_MAX_PROGRESS = 0.9f;
    /** Keeps the memory bounded if a mod loader reports lots of different phases. */
    private static final int MAX_MILESTONES = 256;

    @Nullable
    private final EarlyLoadingStartupProfile profile;
    private final long startNanos;
    private final Map<String, Long> milestones = new LinkedHashMap<>();
    private final Map<String, String> meterKeys = new HashMap<>();
    @Nullable
    private String anchorKey;
    private long anchorMillis;
    private long anchorExpectedMillis;
    private String latestLabel = "";
    private float progress;
    private long completedMillis = -1L;
    private StartupStatus status = StartupStatus.UNKNOWN;

    /**
     * @param profile What the last game starts looked like, or {@code null} if there were none.
     * @param startNanos When the early window opened, in {@link System#nanoTime()} time.
     */
    public EarlyLoadingStartupTracker(@Nullable EarlyLoadingStartupProfile profile, long startNanos) {
        this.profile = profile;
        this.startNanos = startNanos;
    }

    /**
     * The mod loader started a new phase or task, like "Discovering mod files".
     */
    public void onPhase(@NotNull String label, long nowNanos) {
        String text = label.strip();
        if (text.isEmpty()) {
            return;
        }
        this.latestLabel = text;
        recordMilestone(phaseKey(text), elapsedMillis(nowNanos));
    }

    /**
     * Updates the progress with the progress meters the mod loader shows right now.
     *
     * @param meters The progress meters in the order of the mod loader, the most specific one last.
     */
    @NotNull
    public StartupStatus update(@NotNull List<Meter> meters, long nowNanos) {
        long elapsed = elapsedMillis(nowNanos);
        Meter phaseMeter = null;
        Meter stepMeter = null;
        for (Meter meter : meters) {
            if (meter.name().isBlank()) {
                continue;
            }
            recordMilestone(meterKey(meter.name()), elapsed);
            phaseMeter = meter;
            if (meter.steps() > 0) {
                stepMeter = meter;
            }
        }
        if (this.completedMillis < 0L) {
            this.progress = Math.max(this.progress, Math.min(1.0f, estimate(elapsed, stepMeter)));
        }
        String phase = (phaseMeter != null) ? phaseMeter.name().strip() : this.latestLabel;
        int steps = (stepMeter != null) ? stepMeter.steps() : -1;
        int step = (stepMeter != null) ? Math.max(0, Math.min(stepMeter.current(), steps)) : -1;
        this.status = new StartupStatus(this.progress, phase, step, steps, etaSeconds());
        return this.status;
    }

    /** The status of the last update. */
    @NotNull
    public StartupStatus status() {
        return this.status;
    }

    /**
     * Marks the game start as done, which fills the progress.
     */
    public void complete(long nowNanos) {
        if (this.completedMillis >= 0L) {
            return;
        }
        this.completedMillis = elapsedMillis(nowNanos);
        this.progress = 1.0f;
        this.status = new StartupStatus(1.0f, this.status.phase(), this.status.step(), this.status.steps(), 0);
    }

    public boolean isComplete() {
        return this.completedMillis >= 0L;
    }

    /**
     * The profile to save for the next game start: this start blended into the old profile. {@code null} until {@link #complete(long)} got called.
     */
    @Nullable
    public EarlyLoadingStartupProfile finishedProfile() {
        if (this.completedMillis < 0L) {
            return null;
        }
        EarlyLoadingStartupProfile thisStart = new EarlyLoadingStartupProfile(this.completedMillis, this.milestones);
        return (this.profile != null) ? this.profile.blend(thisStart) : thisStart;
    }

    private float estimate(long elapsedMillis, @Nullable Meter stepMeter) {
        if (this.profile == null) {
            return FIRST_START_MAX_PROGRESS * (1.0f - (float) Math.exp(-elapsedMillis / FIRST_START_TIME_CONSTANT_MILLIS));
        }
        long base = this.anchorExpectedMillis;
        long next = this.profile.nextMilestoneMillis(base);
        float share;
        if (stepMeter != null && this.anchorKey != null && this.anchorKey.equals(meterKey(stepMeter.name()))) {
            share = stepMeter.current() / (float) stepMeter.steps();
        } else {
            long expectedDuration = next - base;
            share = (expectedDuration <= 0L) ? MAX_TIMED_PHASE_SHARE : Math.min(MAX_TIMED_PHASE_SHARE, (elapsedMillis - this.anchorMillis) / (float) expectedDuration);
        }
        share = Math.max(0.0f, Math.min(1.0f, share));
        return (base + (next - base) * share) / (float) this.profile.totalMillis();
    }

    private int etaSeconds() {
        if (this.completedMillis >= 0L) {
            return 0;
        }
        if (this.profile == null) {
            return -1;
        }
        return (int) Math.ceil(this.profile.totalMillis() * (1.0f - this.progress) / 1000.0);
    }

    private void recordMilestone(String key, long elapsedMillis) {
        if (key.isEmpty() || this.milestones.containsKey(key) || this.milestones.size() >= MAX_MILESTONES) {
            return;
        }
        this.milestones.put(key, elapsedMillis);
        Long expected = (this.profile != null) ? this.profile.milestoneMillis(key) : null;
        // The anchor only moves forward, so a phase that happens earlier than usual can't move the progress back
        if (expected != null && expected >= this.anchorExpectedMillis) {
            this.anchorKey = key;
            this.anchorMillis = elapsedMillis;
            this.anchorExpectedMillis = expected;
        }
    }

    private String meterKey(String name) {
        if (this.meterKeys.size() > MAX_MILESTONES) {
            this.meterKeys.clear();
        }
        return this.meterKeys.computeIfAbsent(name, EarlyLoadingStartupTracker::phaseKey);
    }

    private long elapsedMillis(long nowNanos) {
        return Math.max(0L, (nowNanos - this.startNanos) / 1_000_000L);
    }

    /**
     * Turns a phase label into a key that stays the same between game starts: lower case, with numbers (versions, mod counts) replaced by {@code #}.
     */
    @NotNull
    static String phaseKey(@NotNull String label) {
        StringBuilder key = new StringBuilder(label.length());
        boolean lastWasDigit = false;
        boolean lastWasSpace = false;
        for (int i = 0; i < label.length(); i++) {
            char ch = label.charAt(i);
            if (Character.isDigit(ch)) {
                if (!lastWasDigit) {
                    key.append('#');
                }
                lastWasDigit = true;
                lastWasSpace = false;
            } else if (Character.isWhitespace(ch)) {
                if (!lastWasSpace && key.length() > 0) {
                    key.append(' ');
                }
                lastWasDigit = false;
                lastWasSpace = true;
            } else {
                key.append(Character.toLowerCase(ch));
                lastWasDigit = false;
                lastWasSpace = false;
            }
        }
        return key.toString().strip();
    }

    /**
     * A progress meter of the mod loader.
     *
     * @param steps The steps of the meter, or 0 if it has none.
     */
    public record Meter(@NotNull String name, int current, int steps) {
    }

}
