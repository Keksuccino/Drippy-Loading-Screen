package de.keksuccino.drippyloadingscreen.earlyshared.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The options of Minecraft's {@code options.txt} that the early window needs. The early window runs before Minecraft, so it reads them from the file.
 *
 * @param darkMojangStudiosBackground Minecraft's "Monochrome Logo" option, which makes the loading screen black instead of red.
 * @param guiScale Minecraft's GUI scale option, {@link EarlyLoadingGuiScale#AUTO} for "Auto".
 * @param forceUnicodeFont Minecraft's "Force Unicode Font" option, which affects the GUI scale.
 * @param preferredGraphicsBackend The graphics backend Minecraft prefers, in lower case, or an empty text if there is none.
 * @param startedCleanly If the last game start didn't crash. Minecraft ignores the preferred graphics backend after a crash.
 */
public record MinecraftOptionsFile(boolean darkMojangStudiosBackground, int guiScale, boolean forceUnicodeFont, @NotNull String preferredGraphicsBackend, boolean startedCleanly) {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The values Minecraft uses when it has no options file yet. */
    public static final MinecraftOptionsFile DEFAULTS = new MinecraftOptionsFile(false, EarlyLoadingGuiScale.AUTO, false, "", true);

    /**
     * Reads {@code options.txt} of the game directory, or returns the {@link #DEFAULTS} if it doesn't exist yet or can't be read.
     */
    @NotNull
    public static MinecraftOptionsFile read(@Nullable Path gameDirectory) {
        if (gameDirectory == null) {
            return DEFAULTS;
        }
        Path file = gameDirectory.resolve("options.txt");
        if (!Files.isRegularFile(file)) {
            return DEFAULTS;
        }
        try {
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to read Minecraft options from {}", file, ex);
            return DEFAULTS;
        }
    }

    /**
     * Parses the lines of an options file, like {@code guiScale:2}. Missing and invalid values keep their {@link #DEFAULTS}.
     */
    @NotNull
    public static MinecraftOptionsFile parse(@NotNull List<String> lines) {
        boolean dark = DEFAULTS.darkMojangStudiosBackground();
        int guiScale = DEFAULTS.guiScale();
        boolean forceUnicode = DEFAULTS.forceUnicodeFont();
        String backend = DEFAULTS.preferredGraphicsBackend();
        boolean startedCleanly = DEFAULTS.startedCleanly();
        for (String line : lines) {
            int separator = line.indexOf(':');
            if (separator <= 0) {
                continue;
            }
            String value = normalizeValue(line.substring(separator + 1));
            switch (line.substring(0, separator).trim()) {
                case "darkMojangStudiosBackground" -> dark = Boolean.parseBoolean(value);
                case "guiScale" -> guiScale = parseGuiScale(value, guiScale);
                case "forceUnicodeFont" -> forceUnicode = Boolean.parseBoolean(value);
                case "preferredGraphicsBackend" -> backend = value;
                case "startedCleanly" -> startedCleanly = Boolean.parseBoolean(value);
                default -> {
                }
            }
        }
        return new MinecraftOptionsFile(dark, guiScale, forceUnicode, backend, startedCleanly);
    }

    private static int parseGuiScale(String value, int fallback) {
        try {
            return Math.max(EarlyLoadingGuiScale.AUTO, Integer.parseInt(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    /** Trims the value, removes quotes around it and makes it lower case. */
    private static String normalizeValue(String raw) {
        String value = raw.trim();
        if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value.toLowerCase(Locale.ROOT);
    }

}
