//#if MC >= 1.15 && MC < 1.21.2
package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 빠른 그리기 엔진: 1.21.1 은 빛나는(발광) 엔티티가 하나도 없어도 매 프레임 외곽선 화면을
 * 전체 화면에 한 번 더 덮어 그림 (비어 있어서 보이는 차이는 없음). 이번 프레임에 외곽선을 만들었을 때만 그림.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Unique
    private boolean damoon$outlined;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void damoon$frameStart(CallbackInfo ci) {
        damoon$outlined = false;
    }

    /** renderLevel 안 첫 번째 PostChain.process = 발광 엔티티 외곽선 (있을 때만 불림) */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/PostChain;process(F)V"))
    private void damoon$outlineMade(CallbackInfo ci) {
        damoon$outlined = true;
    }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void damoon$skipEmptyOutline(CallbackInfo ci) {
        if (Perf.fastRender && !damoon$outlined) ci.cancel();
    }
}
//#endif
