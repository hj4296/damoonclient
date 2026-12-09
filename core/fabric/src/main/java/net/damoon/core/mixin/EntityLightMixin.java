//#if MC >= 1.15
package net.damoon.core.mixin;

import net.damoon.core.LightCache;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 빠른 그리기 엔진: 몹의 밝기는 그 자리의 블록 빛으로 정해져서 한 틱 동안 바뀌지 않음.
 * 원래는 프레임마다 다시 계산하므로, 틱마다 한 번만 계산해서 엔티티에 붙여 둠.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityLightMixin {
    @Inject(method = "getPackedLightCoords", at = @At("HEAD"), cancellable = true)
    private void damoon$cached(Entity entity, float partialTicks, CallbackInfoReturnable<Integer> cir) {
        if (Perf.fastRender && entity instanceof LightCache && ((LightCache) entity).damoon$lightTick() == Perf.tick) cir.setReturnValue(((LightCache) entity).damoon$light());
    }

    @Inject(method = "getPackedLightCoords", at = @At("RETURN"))
    private void damoon$store(Entity entity, float partialTicks, CallbackInfoReturnable<Integer> cir) {
        if (entity instanceof LightCache) ((LightCache) entity).damoon$setLight(cir.getReturnValueI(), Perf.tick);
    }
}
//#endif
