package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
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

/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow @Final private Map<ParticleRenderType, ParticleGroup<?>> particles;
    @Shadow @Final private Queue<Particle> particlesToAdd;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void damoon$limit(Particle particle, CallbackInfo ci) {
        if (!Perf.particles) return;
        int count = particlesToAdd.size();
        for (ParticleGroup<?> g : particles.values()) count += g.size();
        Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        double d2 = 0;
        if (cam != null && cam.isInitialized()) {
            Vec3 c = cam.position();
            ParticleAccessor p = (ParticleAccessor) particle;
            double dx = p.damoon$x() - c.x, dy = p.damoon$y() - c.y, dz = p.damoon$z() - c.z;
            d2 = dx * dx + dy * dy + dz * dz;
        }
        if (Perf.cullParticle(count, d2)) ci.cancel();
    }
}
