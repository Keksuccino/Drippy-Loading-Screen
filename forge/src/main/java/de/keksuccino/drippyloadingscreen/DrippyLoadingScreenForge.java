package de.keksuccino.drippyloadingscreen;

import de.keksuccino.drippyloadingscreen.forge.EarlyLoadingEditorScreen;
import de.keksuccino.drippyloadingscreen.platform.Services;
import net.minecraftforge.fml.common.Mod;

@Mod(DrippyLoadingScreen.MOD_ID)
public class DrippyLoadingScreenForge {
    
    public DrippyLoadingScreenForge() {

        DrippyLoadingScreen.init();

        if (Services.PLATFORM.isOnClient()) {
            DrippyEvents.earlyLoadingEditorScreenSupplier = EarlyLoadingEditorScreen::new;
        }

    }

}