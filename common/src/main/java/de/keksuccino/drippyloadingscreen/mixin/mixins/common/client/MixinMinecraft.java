package de.keksuccino.drippyloadingscreen.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import de.keksuccino.drippyloadingscreen.util.window.OffscreenTestClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public class MixinMinecraft {

    /** @reason Keeps the game window hidden in the dev-only off-screen test client mode (see OffscreenTestClient and TESTING_GUIDELINES.md). */
    @WrapWithCondition(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwShowWindow(J)V", remap = false))
    private boolean cancel_glfwShowWindow_Drippy(long window) {
        return !OffscreenTestClient.isEnabled();
    }

}
