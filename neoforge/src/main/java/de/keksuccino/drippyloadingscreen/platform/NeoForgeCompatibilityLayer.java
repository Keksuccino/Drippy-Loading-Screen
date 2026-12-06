package de.keksuccino.drippyloadingscreen.platform;

import de.keksuccino.drippyloadingscreen.platform.services.IPlatformCompatibilityLayer;

public class NeoForgeCompatibilityLayer implements IPlatformCompatibilityLayer {

    @Override
    public void finishEarlyLoadingScreen() {
        // Drippy's early window stops drawing by itself when NeoForge asks it for the loading overlay, which happens right before this gets called
    }

}
