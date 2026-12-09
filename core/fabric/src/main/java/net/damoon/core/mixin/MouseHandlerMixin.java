package net.damoon.core.mixin;

import net.damoon.core.Zoom;
import net.damoon.core.common.Cps;
import net.minecraft.client.MouseHandler;
//#if MC >= 1.21.9
import net.minecraft.client.input.MouseButtonInfo;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void damoon$zoomScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (Zoom.onScroll(yOffset)) ci.cancel();
    }

//#if MC < 1.21.9
    @Inject(method = "onPress", at = @At("HEAD"))
    private void damoon$countClick(long window, int button, int action, int modifiers, CallbackInfo ci) {
        if (action == 1) Cps.click(button); // 1 = GLFW_PRESS
//#else
    @Inject(method = "onButton", at = @At("HEAD"))
    private void damoon$countClick(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == 1) Cps.click(info.button()); // 1 = GLFW_PRESS
//#endif
    }
}
