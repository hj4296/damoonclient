package net.damoon.iridium.mixin;

import net.damoon.iridium.bench.Bench;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 벤치마크용 프레임 시각 기록 (-Diridium.bench 일 때만 적용) */
@Mixin(GameRenderer.class)
public abstract class BenchFrameMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void iridium$benchFrame(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
        Bench.frame();
    }
}
