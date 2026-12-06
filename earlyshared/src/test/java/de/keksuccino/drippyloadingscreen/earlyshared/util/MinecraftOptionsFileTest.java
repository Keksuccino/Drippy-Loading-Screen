package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MinecraftOptionsFileTest {

    @TempDir
    Path gameDirectory;

    @Test
    void readsTheOptionsTheEarlyWindowNeeds() throws IOException {
        Files.write(this.gameDirectory.resolve("options.txt"), List.of(
                "version:4903",
                "darkMojangStudiosBackground:true",
                "guiScale:3",
                "forceUnicodeFont:true",
                "preferredGraphicsBackend:\"Vulkan\"",
                "startedCleanly:false"
        ), StandardCharsets.UTF_8);
        MinecraftOptionsFile options = MinecraftOptionsFile.read(this.gameDirectory);
        assertTrue(options.darkMojangStudiosBackground());
        assertEquals(3, options.guiScale());
        assertTrue(options.forceUnicodeFont());
        assertEquals("vulkan", options.preferredGraphicsBackend());
        assertFalse(options.startedCleanly());
    }

    @Test
    void usesMinecraftsDefaultsWithoutFile() {
        assertEquals(MinecraftOptionsFile.DEFAULTS, MinecraftOptionsFile.read(this.gameDirectory));
        assertEquals(MinecraftOptionsFile.DEFAULTS, MinecraftOptionsFile.read(null));
        assertEquals(EarlyLoadingGuiScale.AUTO, MinecraftOptionsFile.DEFAULTS.guiScale());
    }

    @Test
    void keepsTheDefaultsOfInvalidValues() {
        MinecraftOptionsFile options = MinecraftOptionsFile.parse(List.of("guiScale:big", "guiScale", ":3", "darkMojangStudiosBackground:maybe"));
        assertEquals(EarlyLoadingGuiScale.AUTO, options.guiScale());
        assertFalse(options.darkMojangStudiosBackground());
        assertEquals(EarlyLoadingGuiScale.AUTO, MinecraftOptionsFile.parse(List.of("guiScale:-4")).guiScale());
    }

}
