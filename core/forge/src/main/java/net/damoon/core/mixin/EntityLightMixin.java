package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 빠른 그리기 엔진: 몹·파티클의 밝기는 그 자리의 블록 빛으로 정해져서 한 틱 동안 바뀌지 않음.
 * 그런데 원래는 프레임마다(엔티티·파티클마다) 다시 계산하므로, 틱마다 한 번만 계산해 둠.
 */
@Mixin(Entity.class)
public abstract class EntityLightMixin {
    @Unique
    private int damoon$lightTick = Integer.MIN_VALUE, damoon$light;

    @Inject(method = "getBrightnessForRender", at = @At("HEAD"), cancellable = true)
//#if MC >= 1.12
    private void damoon$cached(CallbackInfoReturnable<Integer> cir) {
//#else
    private void damoon$cached(float partialTicks, CallbackInfoReturnable<Integer> cir) {
//#endif
        if (Perf.fastRender && damoon$lightTick == Perf.tick) cir.setReturnValue(damoon$light);
    }

    @Inject(method = "getBrightnessForRender", at = @At("RETURN"))
//#if MC >= 1.12
    private void damoon$store(CallbackInfoReturnable<Integer> cir) {
//#else
    private void damoon$store(float partialTicks, CallbackInfoReturnable<Integer> cir) {
//#endif
        damoon$light = cir.getReturnValue();
        damoon$lightTick = Perf.tick;
    }
}
