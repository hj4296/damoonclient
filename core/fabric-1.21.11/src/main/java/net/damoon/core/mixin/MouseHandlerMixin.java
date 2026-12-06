package net.damoon.core.mixin;

import net.damoon.core.Cps;
import net.damoon.core.PauseKey;
import net.damoon.core.Zoom;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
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

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void damoon$countClick(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action != 1) return; // 1 = GLFW_PRESS
        Cps.click(info.button());
        // 게임 메뉴 키를 마우스 버튼으로 바꿨으면 같은 버튼으로 메뉴 닫기
        if (PauseKey.closeWithMouse(info.button())) ci.cancel();
    }
}
