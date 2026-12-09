package net.damoon.core.mixin;

import net.damoon.core.LightCache;

import net.damoon.core.common.Perf;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 빠른 그리기 엔진: 파티클 밝기도 틱마다 한 번만 계산 */
@Mixin(Particle.class)
public abstract class ParticleLightMixin {
//#if MC >= 26.1
    @Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "getLightColor", at = @At("HEAD"), cancellable = true)
//#endif
    private void damoon$cached(float partialTick, CallbackInfoReturnable<Integer> cir) {
        LightCache c = (LightCache) this;
        if (Perf.fastRender && c.damoon$lightTick() == Perf.tick) cir.setReturnValue(c.damoon$light());
    }

//#if MC >= 26.1
    @Inject(method = "getLightCoords", at = @At("RETURN"))
//#else
    @Inject(method = "getLightColor", at = @At("RETURN"))
//#endif
    private void damoon$store(float partialTick, CallbackInfoReturnable<Integer> cir) {
        ((LightCache) this).damoon$setLight(cir.getReturnValueI(), Perf.tick);
    }
}
