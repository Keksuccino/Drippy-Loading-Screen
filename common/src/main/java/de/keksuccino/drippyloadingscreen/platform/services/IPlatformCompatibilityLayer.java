package de.keksuccino.drippyloadingscreen.platform.services;

public interface IPlatformCompatibilityLayer {

    /**
     * Tells Drippy's early loading screen that the loading screen of the game start took over, so it stops drawing. Does nothing on loaders
     * without early loading screen, or when the early loading screen isn't Drippy's.
     */
    void finishEarlyLoadingScreen();

}
