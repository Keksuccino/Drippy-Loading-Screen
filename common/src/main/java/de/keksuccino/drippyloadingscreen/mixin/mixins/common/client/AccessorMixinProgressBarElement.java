package de.keksuccino.drippyloadingscreen.mixin.mixins.common.client;

import de.keksuccino.fancymenu.customization.element.elements.progressbar.ProgressBarElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ProgressBarElement.class)
public interface AccessorMixinProgressBarElement {

    @Invoker(value = "setSmoothedProgress", remap = false)
    void invokeSetSmoothedProgress_Drippy(float progress);

}
