//#if MC < 1.21.5
package net.damoon.core.mixin;

import com.mojang.blaze3d.platform.Window;
import net.damoon.core.RenderScaler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 렌더 해상도 자동 조절 (1.21.4 까지): 월드를 그리는 동안 화면 크기를 작은 버퍼 크기로 알려 줌 (그리는 영역이 맞게) */
@Mixin(Window.class)
public abstract class WindowSizeMixin {
    @Inject(method = "getWidth", at = @At("HEAD"), cancellable = true)
    private void damoon$scaledWidth(CallbackInfoReturnable<Integer> cir) {
        if (RenderScaler.active()) cir.setReturnValue(RenderScaler.width());
    }

    @Inject(method = "getHeight", at = @At("HEAD"), cancellable = true)
    private void damoon$scaledHeight(CallbackInfoReturnable<Integer> cir) {
        if (RenderScaler.active()) cir.setReturnValue(RenderScaler.height());
    }
}
//#endif
