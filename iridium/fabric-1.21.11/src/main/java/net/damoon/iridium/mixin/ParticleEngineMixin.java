package net.damoon.iridium.mixin;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.Stats;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 파티클이 설정한 개수를 넘으면 새 파티클을 더 만들지 않음.
 * (바닐라는 종류별로 16384개까지 쌓여서 폭발·농장 근처에서 FPS가 크게 떨어짐)
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    /** 지난 틱 끝에 세어 둔 파티클 수 (매번 다 세지 않으려고) */
    @Unique
    private int iridium$liveCount;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void iridium$limit(Particle particle, CallbackInfo ci) {
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        if (!cfg.particleLimitActive()) return;
        ParticleRenderType group = particle.getGroup();
        // 아이템 줍기 애니메이션, 엘더 가디언 화면 효과, 보이지 않는 파티클은 제한하지 않음
        if (group == ParticleRenderType.ITEM_PICKUP || group == ParticleRenderType.ELDER_GUARDIANS
                || group == ParticleRenderType.NO_RENDER) {
            return;
        }
        int pending = ((ParticleEngineAccessor) this).iridium$getParticlesToAdd().size();
        if (iridium$liveCount + pending >= cfg.maxParticles) {
            Stats.particles++;
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void iridium$count(CallbackInfo ci) {
        int total = 0;
        for (ParticleGroup<?> g : ((ParticleEngineAccessor) this).iridium$getParticles().values()) total += g.size();
        iridium$liveCount = total;
    }

    @Inject(method = "clearParticles", at = @At("TAIL"))
    private void iridium$reset(CallbackInfo ci) {
        iridium$liveCount = 0;
    }
}
