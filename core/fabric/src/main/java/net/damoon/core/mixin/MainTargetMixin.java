package net.damoon.core.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.damoon.core.RenderScaler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 렌더 해상도 자동 조절: 월드를 그리는 동안에는 게임의 화면 버퍼 대신 작은 버퍼를 돌려줌 */
@Mixin(Minecraft.class)
public abstract class MainTargetMixin {
    @Inject(method = "getMainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void damoon$scaledTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget t = RenderScaler.target();
        if (t != null) cir.setReturnValue(t);
    }
}
