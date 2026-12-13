package net.damoon.iridium.mixin;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import net.damoon.iridium.bench.Bench;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 벤치마크용: 화면 넘기기(그래픽 드라이버가 그리기를 마칠 때까지 기다리는 시간 포함)에 걸린 시간 (-Diridium.bench 일 때만) */
@Mixin(RenderSystem.class)
public abstract class BenchSwapMixin {
    @Inject(method = "flipFrame", at = @At("HEAD"))
    private static void iridium$benchSwapStart(Window window, com.mojang.blaze3d.TracyFrameCapture capture, CallbackInfo ci) {
        Bench.timeStart(Bench.T_SWAP);
    }

    @Inject(method = "flipFrame", at = @At("RETURN"))
    private static void iridium$benchSwapEnd(Window window, com.mojang.blaze3d.TracyFrameCapture capture, CallbackInfo ci) {
        Bench.timeEnd(Bench.T_SWAP);
    }
}
