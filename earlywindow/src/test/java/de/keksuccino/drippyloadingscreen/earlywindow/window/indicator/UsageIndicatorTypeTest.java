package de.keksuccino.drippyloadingscreen.earlywindow.window.indicator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.SystemUsageSampler.UsageSnapshot;
import org.junit.jupiter.api.Test;

class UsageIndicatorTypeTest {

    private static final long MB = 1024L * 1024L;
    private static final UsageSnapshot SNAPSHOT = new UsageSnapshot(0.426f, 512L * MB, 2048L * MB);

    @Test
    void resolvesCpuPlaceholders() {
        assertEquals("CPU: 43%", UsageIndicatorType.CPU.formatText("CPU: {usage}%", SNAPSHOT));
    }

    @Test
    void resolvesMemoryPlaceholders() {
        assertEquals("512/2048 MB (25%)", UsageIndicatorType.MEMORY.formatText("{used}/{max} MB ({usage}%)", SNAPSHOT));
    }

    @Test
    void resolvesRepeatedPlaceholders() {
        assertEquals("25 25", UsageIndicatorType.MEMORY.formatText("{usage} {usage}", SNAPSHOT));
    }

    @Test
    void leavesMemoryOnlyPlaceholdersOfTheCpuIndicatorUntouched() {
        assertEquals("{used} {max}", UsageIndicatorType.CPU.formatText("{used} {max}", SNAPSHOT));
    }

    @Test
    void showsUnknownValuesAsQuestionMarks() {
        assertEquals("? ? ?", UsageIndicatorType.MEMORY.formatText("{usage} {used} {max}", UsageSnapshot.UNKNOWN));
        assertEquals("?", UsageIndicatorType.CPU.formatText("{usage}", UsageSnapshot.UNKNOWN));
    }

    @Test
    void emptyTemplatesStayEmpty() {
        assertEquals("", UsageIndicatorType.CPU.formatText("", SNAPSHOT));
        assertEquals("", UsageIndicatorType.CPU.formatText(null, SNAPSHOT));
    }

    @Test
    void reportsUsageOfTheMatchingResource() {
        assertEquals(0.426f, UsageIndicatorType.CPU.usage(SNAPSHOT), 0.0001f);
        assertEquals(0.25f, UsageIndicatorType.MEMORY.usage(SNAPSHOT), 0.0001f);
        assertEquals(1.0f, UsageIndicatorType.CPU.usage(new UsageSnapshot(1.5f, 1L, 1L)), 0.0001f);
        assertTrue(UsageIndicatorType.CPU.usage(UsageSnapshot.UNKNOWN) < 0.0f);
        assertTrue(UsageIndicatorType.MEMORY.usage(UsageSnapshot.UNKNOWN) < 0.0f);
    }

}
