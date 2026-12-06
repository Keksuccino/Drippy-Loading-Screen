package de.keksuccino.drippyloadingscreen.earlyshared.startup;

import org.jetbrains.annotations.NotNull;

/**
 * What the early window knows about the game start at one moment.
 *
 * @param progress The estimated overall progress between 0 and 1.
 * @param phase What the mod loader is doing right now, or an empty text if unknown.
 * @param step The finished steps of the current phase, or -1 if the phase has no steps.
 * @param steps The steps of the current phase, or -1 if the phase has no steps.
 * @param etaSeconds The estimated seconds until the early window is done, or -1 if unknown.
 */
public record StartupStatus(float progress, @NotNull String phase, int step, int steps, int etaSeconds) {

    public static final StartupStatus UNKNOWN = new StartupStatus(0.0f, "", -1, -1, -1);

}
