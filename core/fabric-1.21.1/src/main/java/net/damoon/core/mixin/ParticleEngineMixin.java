package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.core.common.Perf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Queue;

/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한, 화면 뒤쪽 파티클은 그리지 않기 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow @Final private Map<ParticleRenderType, Queue<Particle>> particles;
    @Shadow @Final private Queue<Particle> particlesToAdd;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void damoon$limit(Particle particle, CallbackInfo ci) {
        if (!Perf.particles) return;
        int count = particlesToAdd.size();
        for (Queue<Particle> q : particles.values()) count += q.size();
        Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        double d2 = 0;
        if (cam != null && cam.isInitialized()) {
            Vec3 c = cam.getPosition();
            ParticleAccessor p = (ParticleAccessor) particle;
            double dx = p.damoon$x() - c.x, dy = p.damoon$y() - c.y, dz = p.damoon$z() - c.z;
            d2 = dx * dx + dy * dy + dz * dz;
        }
        if (Perf.cullParticle(count, d2)) ci.cancel();
    }

    /** 화면 뒤쪽 파티클은 그리지 않기 (1.21.1 은 원래 시야 밖 파티클도 다 그림) */
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private void damoon$view(Particle particle, VertexConsumer buffer, Camera camera, float partialTick) {
        if (Perf.particleView) {
            Vec3 c = camera.getPosition();
            Vector3f f = camera.getLookVector();
            ParticleAccessor p = (ParticleAccessor) particle;
            if (Perf.behindCamera(p.damoon$x() - c.x, p.damoon$y() - c.y, p.damoon$z() - c.z, f.x(), f.y(), f.z())) return;
        }
        particle.render(buffer, camera, partialTick);
    }
}
