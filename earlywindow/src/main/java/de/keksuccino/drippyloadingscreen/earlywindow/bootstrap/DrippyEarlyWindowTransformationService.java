package de.keksuccino.drippyloadingscreen.earlywindow.bootstrap;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import de.keksuccino.drippyloadingscreen.earlywindow.window.DrippyEarlyWindowProvider;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Starts Drippy's early loading window on Forge.<br>
 * Forge only loads its early window providers from its own launcher libraries, but it loads transformation services from the mods folder,
 * right after its own early window opened. So Drippy's early window module is a transformation service without transformers, and takes the
 * early window of Forge over as soon as it gets initialized.
 */
@SuppressWarnings("rawtypes")
public class DrippyEarlyWindowTransformationService implements ITransformationService {

    private static final Logger LOGGER = LogManager.getLogger();

    @Override
    public String name() {
        return "drippy_early_window";
    }

    @Override
    public void onLoad(IEnvironment environment, Set<String> otherServices) {
    }

    /**
     * Runs on the main thread, before any mod gets loaded. The launch target is only known from here on.
     */
    @Override
    public void initialize(IEnvironment environment) {

        // This is to inform Drippy that the early loading module is present
        System.setProperty("drippyloadingscreen.earlywindow.session", UUID.randomUUID().toString());

        String launchTarget = environment.getProperty(IEnvironment.Keys.LAUNCHTARGET.get()).orElse(null);
        try {
            DrippyEarlyWindowProvider.takeOverForgeEarlyWindow(launchTarget);
        } catch (Exception | LinkageError ex) {
            LOGGER.error("[DRIPPY LOADING SCREEN] Failed to take over the early loading window of Forge! Drippy's early loading screen stays disabled.", ex);
        }

    }

    @Override
    public List<ITransformer> transformers() {
        return List.of();
    }

}
