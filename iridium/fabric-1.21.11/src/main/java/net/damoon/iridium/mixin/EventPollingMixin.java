package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.damoon.iridium.IridiumConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 바닐라는 프레임마다 창 입력 확인(glfwPollEvents)을 두 번 함: 화면 넘기기 직전과 직후.
 * FPS가 아주 높으면(한 프레임이 1ms보다 짧으면) 확인 사이에 새로 들어온 입력이 거의 없는데도 확인 비용(운영체제 호출)은 그대로 듦.
 * 그래서 마지막 확인에서 1ms가 안 지났으면 건너뜀: 입력은 운영체제가 모아 두므로 사라지지 않고, 늦어도 1ms 안에 처리됨.
 * FPS가 1000 아래면 모든 확인이 1ms 넘게 떨어져 있어 바닐라와 똑같음.
 */
@Mixin(RenderSystem.class)
public abstract class EventPollingMixin {
    @Unique private static long iridium$lastPoll;
    private static final long IRIDIUM$MIN_GAP_NS = 1_000_000L;

    @Inject(method = "pollEvents", at = @At("HEAD"))
    private static void iridium$polled(CallbackInfo ci) {
        iridium$lastPoll = System.nanoTime();
    }

    @WrapOperation(method = "flipFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;pollEvents()V"))
    private static void iridium$skipRedundantPoll(Operation<Void> original) {
        if (IridiumConfig.INSTANCE.lightEventPollingActive() && System.nanoTime() - iridium$lastPoll < IRIDIUM$MIN_GAP_NS) return;
        original.call();
    }
}
