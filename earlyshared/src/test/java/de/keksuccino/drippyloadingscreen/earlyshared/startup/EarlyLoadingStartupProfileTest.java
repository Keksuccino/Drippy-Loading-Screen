package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EarlyLoadingStartupProfileTest {

    @TempDir
    Path directory;

    @Test
    void savesAndLoadsMilestones() {
        Map<String, Long> milestones = new LinkedHashMap<>();
        milestones.put("discovering mods...", 300L);
        milestones.put("mod construction: deferred queue", 2500L);
        new EarlyLoadingStartupProfile(5000L, milestones).save(this.directory);
        EarlyLoadingStartupProfile loaded = EarlyLoadingStartupProfile.load(this.directory);
        assertEquals(5000L, loaded.totalMillis());
        assertEquals(milestones, loaded.milestones());
    }

    @Test
    void ignoresMissingAndBrokenFiles() throws IOException {
        assertNull(EarlyLoadingStartupProfile.load(this.directory));
        Files.writeString(this.directory.resolve(EarlyLoadingStartupProfile.FILE_NAME), "version=1\ntotal=abc\n", StandardCharsets.UTF_8);
        assertNull(EarlyLoadingStartupProfile.load(this.directory));
        Files.writeString(this.directory.resolve(EarlyLoadingStartupProfile.FILE_NAME), "version=99\ntotal=100\n", StandardCharsets.UTF_8);
        assertNull(EarlyLoadingStartupProfile.load(this.directory), "unknown format versions get ignored");
    }

    @Test
    void findsTheNextMilestone() {
        EarlyLoadingStartupProfile profile = new EarlyLoadingStartupProfile(1000L, Map.of("a", 100L, "b", 400L, "c", 700L));
        assertEquals(100L, profile.nextMilestoneMillis(0L));
        assertEquals(400L, profile.nextMilestoneMillis(100L));
        assertEquals(700L, profile.nextMilestoneMillis(450L));
        assertEquals(1000L, profile.nextMilestoneMillis(700L), "after the last milestone comes the end");
    }

    @Test
    void blendsNewStartsAndDropsPhasesThatDidNotHappen() {
        EarlyLoadingStartupProfile old = new EarlyLoadingStartupProfile(1000L, Map.of("a", 100L, "gone", 500L));
        EarlyLoadingStartupProfile blended = old.blend(new EarlyLoadingStartupProfile(2000L, Map.of("a", 300L, "new", 900L)));
        assertEquals(1500L, blended.totalMillis());
        // "new" started at 45% of the new start, so it stays at 45% of the blended total
        assertEquals(Map.of("a", 200L, "new", 675L), blended.milestones());
    }

    @Test
    void newPhasesNeverLandAfterTheBlendedTotal() {
        EarlyLoadingStartupProfile old = new EarlyLoadingStartupProfile(1000L, Map.of("a", 100L));
        // A much slower start with a late phase the old profile doesn't know
        EarlyLoadingStartupProfile blended = old.blend(new EarlyLoadingStartupProfile(9000L, Map.of("a", 300L, "late", 8800L)));
        assertTrue(blended.milestoneMillis("late") < blended.totalMillis());
    }

    @Test
    void clampsMilestonesToTheTotal() {
        EarlyLoadingStartupProfile profile = new EarlyLoadingStartupProfile(1000L, Map.of("broken", 5000L, "negative", -3L));
        assertEquals(1000L, profile.milestoneMillis("broken"));
        assertEquals(0L, profile.milestoneMillis("negative"));
    }

}
