package net.damoon.core.mixin;

import net.damoon.core.Freelook;
import net.minecraft.client.renderer.WorldRenderer;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Redirect;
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

/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한, 화면 뒤쪽 파티클은 그리지 않기 */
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

    @Unique
    private boolean damoon$viewCull;
    @Unique
    private double damoon$fx, damoon$fy, damoon$fz;

    /** 화면 뒤쪽 파티클은 그리지 않기: 그리기 전에 카메라가 보는 방향을 구해 둠 (1인칭·자유 시점 아닐 때만) */
    @Inject(method = "renderParticles", at = @At("HEAD"))
    private void damoon$look(Entity view, float partialTicks, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        damoon$viewCull = Perf.particleView && view != null && mc.gameSettings.thirdPersonView == 0 && !Freelook.active();
        if (!damoon$viewCull) return;
        float yaw = (view.prevRotationYaw + (view.rotationYaw - view.prevRotationYaw) * partialTicks) * 0.017453292F;
        float pitch = (view.prevRotationPitch + (view.rotationPitch - view.prevRotationPitch) * partialTicks) * 0.017453292F;
        double cp = Math.cos(pitch);
        damoon$fx = -Math.sin(yaw) * cp;
        damoon$fy = -Math.sin(pitch);
        damoon$fz = Math.cos(yaw) * cp;
    }

    @Redirect(method = "renderParticles", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/EntityFX;renderParticle(Lnet/minecraft/client/renderer/WorldRenderer;Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private void damoon$view(EntityFX fx, WorldRenderer wr, Entity view, float pt, float a, float b, float c, float d, float e) {
        if (damoon$viewCull && Perf.behindCamera(fx.posX - EntityFX.interpPosX, fx.posY - EntityFX.interpPosY, fx.posZ - EntityFX.interpPosZ,
                damoon$fx, damoon$fy, damoon$fz)) return;
        fx.renderParticle(wr, view, pt, a, b, c, d, e);
    }
}
