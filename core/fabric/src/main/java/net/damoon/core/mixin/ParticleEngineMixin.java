package net.damoon.core.mixin;

//#if MC < 1.15
import com.mojang.blaze3d.vertex.BufferBuilder;
//#elseif MC < 1.21.9
import com.mojang.blaze3d.vertex.VertexConsumer;
//#endif
import net.damoon.core.GameImpl;
import net.damoon.core.common.Perf;
//#if MC < 1.21.9
//#if MC < 1.19.3
import com.mojang.math.Vector3f;
//#else
import org.joml.Vector3f;
//#endif
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Redirect;
//#endif
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
//#if MC >= 1.21.9
import net.minecraft.client.particle.ParticleGroup;
//#endif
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

//#if MC < 1.21.9
/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한, 화면 뒤쪽 파티클은 그리지 않기 */
//#else
/** 다문 최적화: 파티클 최대 개수와 보이는 거리 제한 */
//#endif
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
//#if MC < 1.21.9
    @Shadow @Final private Map<ParticleRenderType, Queue<Particle>> particles;
//#else
    @Shadow @Final private Map<ParticleRenderType, ParticleGroup<?>> particles;
//#endif
    @Shadow @Final private Queue<Particle> particlesToAdd;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void damoon$limit(Particle particle, CallbackInfo ci) {
        if (!Perf.particles) return;
        int count = particlesToAdd.size();
//#if MC < 1.21.9
        for (Queue<Particle> q : particles.values()) count += q.size();
//#else
        for (ParticleGroup<?> g : particles.values()) count += g.size();
//#endif
        Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        double d2 = 0;
        if (cam != null && cam.isInitialized()) {
            Vec3 c = GameImpl.camPos(cam);
            ParticleAccessor p = (ParticleAccessor) particle;
            double dx = p.damoon$x() - c.x, dy = p.damoon$y() - c.y, dz = p.damoon$z() - c.z;
            d2 = dx * dx + dy * dy + dz * dz;
        }
        if (Perf.cullParticle(count, d2)) ci.cancel();
//#if MC < 1.21.9
    }

    /** 화면 뒤쪽 파티클은 그리지 않기 (원래 시야 밖 파티클도 다 그림) */
//#if MC < 1.15
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/client/Camera;FFFFFF)V"))
    private void damoon$view(Particle particle, BufferBuilder buffer, Camera camera, float partialTick, float a, float b, float c, float d, float e) {
        if (damoon$behind(particle, camera)) return;
        particle.render(buffer, camera, partialTick, a, b, c, d, e);
    }
//#elseif MC < 1.21.4
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private void damoon$view(Particle particle, VertexConsumer buffer, Camera camera, float partialTick) {
        if (damoon$behind(particle, camera)) return;
        particle.render(buffer, camera, partialTick);
    }
//#else
    @Redirect(method = "renderParticleType", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private static void damoon$view(Particle particle, VertexConsumer buffer, Camera camera, float partialTick) {
        if (damoon$behind(particle, camera)) return;
        particle.render(buffer, camera, partialTick);
    }
//#endif

    @Unique
    private static boolean damoon$behind(Particle particle, Camera camera) {
        if (!Perf.particleView) return false;
        Vec3 c = GameImpl.camPos(camera);
//#if MC >= 1.15
        Vector3f f = camera.getLookVector();
        double fx = f.x(), fy = f.y(), fz = f.z();
//#else
        Vec3 f = camera.getLookVector();
        double fx = f.x, fy = f.y, fz = f.z;
//#endif
        ParticleAccessor p = (ParticleAccessor) particle;
        return Perf.behindCamera(p.damoon$x() - c.x, p.damoon$y() - c.y, p.damoon$z() - c.z, fx, fy, fz);
//#endif
    }
}
