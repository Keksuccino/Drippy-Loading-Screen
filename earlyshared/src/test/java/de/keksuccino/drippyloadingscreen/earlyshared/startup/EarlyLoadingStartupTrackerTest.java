package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlyshared.startup.EarlyLoadingStartupTracker.Meter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EarlyLoadingStartupTrackerTest {

    private static final long MILLIS = 1_000_000L;
    private static final float DELTA = 0.0001f;

    /** A start of 10 seconds: discovery at 1 s, mod construction at 2 s, registry setup at 6 s. */
    private static EarlyLoadingStartupProfile profile() {
        return new EarlyLoadingStartupProfile(10_000L, Map.of("discovering mods...", 1000L, "mod construction", 2000L, "registry initialization", 6000L));
    }

    @Test
    void movesThroughThePhasesOfTheProfile() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(profile(), 0L);
        assertEquals(0.05f, tracker.update(List.of(), 500 * MILLIS).progress(), DELTA, "half way to the first milestone");
        assertEquals(0.1f, tracker.update(List.of(new Meter("Discovering mods...", 0, 0)), 1000 * MILLIS).progress(), DELTA);
        // Mod construction has steps, so its steps move the progress between its milestone and the next one
        StartupStatus construction = tracker.update(List.of(new Meter("Mod Construction", 10, 40)), 2000 * MILLIS);
        assertEquals(0.2f + 0.4f * 0.25f, construction.progress(), DELTA);
        assertEquals("Mod Construction", construction.phase());
        assertEquals(10, construction.step());
        assertEquals(40, construction.steps());
        assertEquals(7, construction.etaSeconds());
        assertEquals(0.6f, tracker.update(List.of(new Meter("Registry initialization", 0, 0)), 6000 * MILLIS).progress(), DELTA);
    }

    @Test
    void phasesWithoutStepsNeverRunIntoTheNextPhase() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(profile(), 0L);
        tracker.update(List.of(new Meter("Discovering mods...", 0, 0)), 1000 * MILLIS);
        float stuck = tracker.update(List.of(new Meter("Discovering mods...", 0, 0)), 60_000 * MILLIS).progress();
        assertEquals(0.1f + 0.1f * 0.95f, stuck, DELTA);
    }

    @Test
    void progressNeverGoesBackwards() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(profile(), 0L);
        float late = tracker.update(List.of(new Meter("Registry initialization", 0, 0)), 3000 * MILLIS).progress();
        // A phase the profile expects earlier doesn't move the progress back
        float after = tracker.update(List.of(new Meter("Mod Construction", 0, 40)), 3100 * MILLIS).progress();
        assertTrue(after >= late);
    }

    @Test
    void firstStartFollowsATimeCurveThatNeverFinishesByItself() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(null, 0L);
        float early = tracker.update(List.of(), 1000 * MILLIS).progress();
        float late = tracker.update(List.of(), 600_000 * MILLIS).progress();
        assertTrue(early > 0.0f && early < late);
        assertTrue(late <= 0.9f);
        assertEquals(-1, tracker.status().etaSeconds(), "no estimate without profile");
    }

    @Test
    void phaseFallsBackToTheLatestLabel() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(null, 0L);
        tracker.onPhase("Launching minecraft", 100 * MILLIS);
        StartupStatus status = tracker.update(List.of(), 200 * MILLIS);
        assertEquals("Launching minecraft", status.phase());
        assertEquals(-1, status.step());
        assertEquals(-1, status.steps());
    }

    @Test
    void completingRecordsAProfileForTheNextStart() {
        EarlyLoadingStartupTracker tracker = new EarlyLoadingStartupTracker(null, 0L);
        assertNull(tracker.finishedProfile());
        tracker.onPhase("Loading language provider minecraft 11.0", 100 * MILLIS);
        tracker.update(List.of(new Meter("Complete loading of 42 mods", 1, 42)), 2000 * MILLIS);
        tracker.complete(4000 * MILLIS);
        assertEquals(1.0f, tracker.status().progress());
        assertEquals(0, tracker.status().etaSeconds());
        EarlyLoadingStartupProfile profile = tracker.finishedProfile();
        assertNotNull(profile);
        assertEquals(4000L, profile.totalMillis());
        assertEquals(Map.of("loading language provider minecraft #.#", 100L, "complete loading of # mods", 2000L), profile.milestones());
    }

    @Test
    void phaseKeysIgnoreNumbersCaseAndSpacing() {
        assertEquals("complete loading of # mods", EarlyLoadingStartupTracker.phaseKey("Complete  loading of 137 mods"));
        assertEquals("starting neoforge #.#.#.#-beta", EarlyLoadingStartupTracker.phaseKey(" Starting NeoForge 26.2.0.7-beta "));
    }

}
