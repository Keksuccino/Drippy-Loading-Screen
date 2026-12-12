package de.keksuccino.drippyloadingscreen.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.drippyloadingscreen.util.window.OffscreenTestClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public class MixinWindow {

    // Dev-only off-screen test client mode (see OffscreenTestClient and TESTING_GUIDELINES.md)

    /**
     * @reason Keeps the game window hidden in the off-screen test client mode.
     * Minecraft creates the window hidden and shows it here once the game is set up. The rest of the method still runs,
     * because it syncs the window state and reads the framebuffer size, which also work for hidden windows.
     */
    @WrapOperation(method = "show", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z", remap = false))
    private boolean wrap_SDL_ShowWindow_Drippy(long window, Operation<Boolean> original) {
        if (OffscreenTestClient.isEnabled()) return true;
        return original.call(window);
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    // Targets every constructor that reads the fullscreen option
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/DisplayData;isFullscreen()Z"))
    private boolean modify_isFullscreen_Drippy(boolean fullscreen) {
        return fullscreen && !OffscreenTestClient.isEnabled();
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    @Inject(method = "setFullscreen", at = @At("HEAD"), cancellable = true)
    private void cancel_setFullscreen_Drippy(boolean fullscreen, CallbackInfo info) {
        if (fullscreen && OffscreenTestClient.isEnabled()) info.cancel();
    }

}
