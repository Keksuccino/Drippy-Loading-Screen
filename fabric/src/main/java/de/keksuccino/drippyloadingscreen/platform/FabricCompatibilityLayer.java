package de.keksuccino.drippyloadingscreen.platform;

import de.keksuccino.drippyloadingscreen.platform.services.IPlatformCompatibilityLayer;

public class FabricCompatibilityLayer implements IPlatformCompatibilityLayer {

    @Override
    public void finishEarlyLoadingScreen() {
        // Fabric has no early loading screen
    }

}
