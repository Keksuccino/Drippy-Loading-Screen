package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * How long the game start took the last times, so the early window can estimate the progress of the next start.<br>
 * Remembers when each loading phase started (its milestone) and when the early window was done, in milliseconds since the early window opened.
 * Every finished game start gets blended into the profile, so a single slow start doesn't throw the estimate off.
 */
public final class EarlyLoadingStartupProfile {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final String FILE_NAME = "early_loading_startup_profile.properties";
    private static final int FORMAT_VERSION = 1;
    private static final String VERSION_KEY = "version";
    private static final String TOTAL_KEY = "total";
    private static final String MILESTONE_PREFIX = "milestone.";
    /** Weight of the newest game start when blending it into the profile. */
    private static final double NEW_START_WEIGHT = 0.5;

    private final long totalMillis;
    private final Map<String, Long> milestones;
    /** Milestone times sorted ascending, for finding the next expected milestone quickly. */
    private final long[] sortedMilestoneMillis;

    /**
     * @param milestones Milestones after the total get clamped to it, because no phase can start after the start is done.
     */
    public EarlyLoadingStartupProfile(long totalMillis, @NotNull Map<String, Long> milestones) {
        this.totalMillis = Math.max(1L, totalMillis);
        Map<String, Long> clamped = new LinkedHashMap<>();
        milestones.forEach((key, millis) -> clamped.put(key, Math.max(0L, Math.min(this.totalMillis, millis))));
        this.milestones = Collections.unmodifiableMap(clamped);
        this.sortedMilestoneMillis = this.milestones.values().stream().mapToLong(Long::longValue).sorted().toArray();
    }

    /** How long the early window was open, in milliseconds. */
    public long totalMillis() {
        return this.totalMillis;
    }

    /** When the phase started, in milliseconds since the early window opened, or {@code null} if the profile doesn't know the phase. */
    @Nullable
    public Long milestoneMillis(@NotNull String phaseKey) {
        return this.milestones.get(phaseKey);
    }

    @NotNull
    public Map<String, Long> milestones() {
        return this.milestones;
    }

    /** The first milestone after the given time, or {@link #totalMillis()} if there is none. */
    public long nextMilestoneMillis(long afterMillis) {
        int index = Arrays.binarySearch(this.sortedMilestoneMillis, afterMillis + 1);
        if (index < 0) {
            index = -index - 1;
        }
        return (index < this.sortedMilestoneMillis.length) ? Math.min(this.totalMillis, this.sortedMilestoneMillis[index]) : this.totalMillis;
    }

    /**
     * Blends a finished game start into this profile. Phases that didn't happen in the new start get dropped, so the profile follows changes of the mod list.
     * Phases this profile doesn't know yet keep their share of the new start, so they stay in the same spot relative to the blended total.
     */
    @NotNull
    public EarlyLoadingStartupProfile blend(@NotNull EarlyLoadingStartupProfile newStart) {
        long blendedTotal = blend(this.totalMillis, newStart.totalMillis);
        double newPhaseScale = blendedTotal / (double) newStart.totalMillis;
        Map<String, Long> blended = new LinkedHashMap<>();
        newStart.milestones.forEach((key, millis) -> {
            Long old = this.milestones.get(key);
            blended.put(key, (old != null) ? blend(old, millis) : Math.round(millis * newPhaseScale));
        });
        return new EarlyLoadingStartupProfile(blendedTotal, blended);
    }

    private static long blend(long oldValue, long newValue) {
        return Math.round(oldValue * (1.0 - NEW_START_WEIGHT) + newValue * NEW_START_WEIGHT);
    }

    /**
     * Reads the profile of the Drippy config directory, or returns {@code null} if there is none or it's invalid.
     */
    @Nullable
    public static EarlyLoadingStartupProfile load(@NotNull Path drippyConfigDirectory) {
        Path file = drippyConfigDirectory.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException | IllegalArgumentException ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read the early loading startup profile {}", file, ex);
            return null;
        }
        if (parseLong(properties.getProperty(VERSION_KEY)) != FORMAT_VERSION) {
            return null;
        }
        long total = parseLong(properties.getProperty(TOTAL_KEY));
        if (total <= 0L) {
            return null;
        }
        Map<String, Long> milestones = new LinkedHashMap<>();
        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith(MILESTONE_PREFIX)) {
                long millis = parseLong(properties.getProperty(name));
                if (millis >= 0L) {
                    milestones.put(name.substring(MILESTONE_PREFIX.length()), millis);
                }
            }
        }
        return new EarlyLoadingStartupProfile(total, milestones);
    }

    /**
     * Writes the profile to the Drippy config directory.
     */
    public void save(@NotNull Path drippyConfigDirectory) {
        Properties properties = new Properties();
        properties.setProperty(VERSION_KEY, Integer.toString(FORMAT_VERSION));
        properties.setProperty(TOTAL_KEY, Long.toString(this.totalMillis));
        this.milestones.forEach((key, millis) -> properties.setProperty(MILESTONE_PREFIX + key, Long.toString(millis)));
        Path file = drippyConfigDirectory.resolve(FILE_NAME);
        try {
            Files.createDirectories(drippyConfigDirectory);
            try (OutputStream out = Files.newOutputStream(file)) {
                properties.store(out, "Drippy Loading Screen: how long the last game starts took, for the progress bar of the early loading screen");
            }
        } catch (IOException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to save the early loading startup profile to {}", file, ex);
        }
    }

    private static long parseLong(@Nullable String raw) {
        if (raw == null) {
            return -1L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

}
