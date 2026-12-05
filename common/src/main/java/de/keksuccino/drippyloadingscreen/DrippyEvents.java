package de.keksuccino.drippyloadingscreen;

import de.keksuccino.drippyloadingscreen.customization.DrippyEditTab;
import de.keksuccino.fancymenu.events.screen.InitOrResizeScreenCompletedEvent;
import de.keksuccino.fancymenu.util.event.acara.EventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

public class DrippyEvents {

    @NotNull
    public static Supplier<Screen> earlyLoadingEditorScreenSupplier = () -> null;

    @EventListener
    public void onInitOrResizeScreenCompleted(InitOrResizeScreenCompletedEvent e) {

        if (e.getScreen() instanceof TitleScreen) {
            DrippyEditTab.registerOverlay();
        }

    }

}
