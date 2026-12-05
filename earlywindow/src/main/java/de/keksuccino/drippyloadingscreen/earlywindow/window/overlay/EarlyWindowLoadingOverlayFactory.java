package de.keksuccino.drippyloadingscreen.earlywindow.window.overlay;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Optional;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Creates the loading overlay Minecraft shows after the early window handed its window over.
 *
 * <p>The early window module is a separate jar that NeoForge loads before any mod. When mod loading fails early (for example because a
 * dependency is missing), NeoForge only loads Minecraft and itself, so Drippy's overlay class does not exist then. In that case this
 * factory uses the Vanilla loading overlay, like NeoForge does when it can't use its own overlay, so Minecraft can still show NeoForge's
 * loading error screen.</p>
 */
public final class EarlyWindowLoadingOverlayFactory {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String DRIPPY_OVERLAY_CLASS = "de.keksuccino.drippyloadingscreen.neoforge.CustomLoadingOverlay";
    private static final String VANILLA_OVERLAY_CLASS = "net.minecraft.client.gui.screens.LoadingOverlay";
    private static final String MINECRAFT_CLASS = "net.minecraft.client.Minecraft";
    private static final String RELOAD_INSTANCE_CLASS = "net.minecraft.server.packs.resources.ReloadInstance";

    private final Constructor<?> overlayConstructor;

    private EarlyWindowLoadingOverlayFactory(Constructor<?> overlayConstructor) {
        this.overlayConstructor = overlayConstructor;
    }

    /**
     * @param gameClassLoader The class loader of the game layer, which contains Minecraft and all mods that got loaded.
     */
    public static EarlyWindowLoadingOverlayFactory resolve(ClassLoader gameClassLoader) {
        Class<?>[] parameterTypes;
        try {
            parameterTypes = new Class<?>[] {
                    Class.forName(MINECRAFT_CLASS, false, gameClassLoader),
                    Class.forName(RELOAD_INSTANCE_CLASS, false, gameClassLoader),
                    Consumer.class,
                    boolean.class
            };
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Minecraft classes are missing in the game layer!", ex);
        }
        try {
            return new EarlyWindowLoadingOverlayFactory(findOverlayConstructor(DRIPPY_OVERLAY_CLASS, gameClassLoader, parameterTypes));
        } catch (ClassNotFoundException ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Drippy Loading Screen didn't get loaded, so the early loading window hands over to the Vanilla loading overlay. This happens when the game can't load all mods, for example because a dependency is missing.");
        } catch (ReflectiveOperationException | LinkageError ex) {
            LOGGER.error("[DRIPPY LOADING SCREEN] Failed to get Drippy's loading overlay! Using the Vanilla loading overlay instead.", ex);
        }
        try {
            return new EarlyWindowLoadingOverlayFactory(findOverlayConstructor(VANILLA_OVERLAY_CLASS, gameClassLoader, parameterTypes));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Vanilla loading overlay class is missing in the game layer!", ex);
        }
    }

    private static Constructor<?> findOverlayConstructor(String className, ClassLoader gameClassLoader, Class<?>[] parameterTypes) throws ReflectiveOperationException {
        return Class.forName(className, false, gameClassLoader).getConstructor(parameterTypes);
    }

    public Object create(Object minecraft, Object reloadInstance, Consumer<Optional<Throwable>> onFinish, boolean fadeIn) {
        try {
            return this.overlayConstructor.newInstance(minecraft, reloadInstance, onFinish, fadeIn);
        } catch (InvocationTargetException ex) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create loading overlay " + this.overlayConstructor.getDeclaringClass().getName() + "!", ex.getCause());
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("[DRIPPY LOADING SCREEN] Failed to create loading overlay " + this.overlayConstructor.getDeclaringClass().getName() + "!", ex);
        }
    }

}
