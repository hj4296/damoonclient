package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한 */
@Mixin(EffectRenderer.class)
public abstract class EffectRendererMixin {
    @Shadow
    private List<EntityFX>[][] fxLayers;

    @Inject(method = "addEffect", at = @At("HEAD"), cancellable = true)
    private void damoon$limit(EntityFX fx, CallbackInfo ci) {
        if (!Perf.particles || fx == null) return;
        int count = 0;
        for (List<EntityFX>[] layer : fxLayers) for (List<EntityFX> l : layer) count += l.size();
        Entity view = Minecraft.getMinecraft().getRenderViewEntity();
        double d2 = view == null ? 0 : fx.getDistanceSqToEntity(view);
        if (Perf.cullParticle(count, d2)) ci.cancel();
    }
}
