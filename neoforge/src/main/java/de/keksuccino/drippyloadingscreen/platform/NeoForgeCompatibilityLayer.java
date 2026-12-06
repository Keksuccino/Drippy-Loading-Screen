package de.keksuccino.drippyloadingscreen.platform;

import de.keksuccino.drippyloadingscreen.platform.services.IPlatformCompatibilityLayer;
import net.neoforged.fml.loading.EarlyLoadingScreenController;
import net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider;

public class NeoForgeCompatibilityLayer implements IPlatformCompatibilityLayer {

    /** The name of Drippy's early window provider (DrippyEarlyWindowProvider of the earlywindow module, which this module can't access). */
    private static final String EARLY_WINDOW_PROVIDER_NAME = "drippy_early_window";

    @Override
    public void finishEarlyLoadingScreen() {
        // Drippy's early window keeps drawing after NeoForge handed its window over to Minecraft, until this tells it to stop
        if (EarlyLoadingScreenController.current() instanceof ImmediateWindowProvider provider && EARLY_WINDOW_PROVIDER_NAME.equals(provider.name())) {
            provider.completeProgress();
        }
    }

}
