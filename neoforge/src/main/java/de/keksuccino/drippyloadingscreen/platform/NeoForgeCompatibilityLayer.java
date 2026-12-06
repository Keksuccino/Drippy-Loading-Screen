package de.keksuccino.drippyloadingscreen.platform;

import de.keksuccino.drippyloadingscreen.platform.services.IPlatformCompatibilityLayer;

public class NeoForgeCompatibilityLayer implements IPlatformCompatibilityLayer {

    @Override
    public void finishEarlyLoadingScreen() {
        // Drippy's early window is already done, because NeoForge doesn't tick it after handing its window over to Minecraft in this version
    }

}
