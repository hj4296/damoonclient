package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.damoon.iridium.bench.Bench;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 벤치마크용: 게임 자체 프로파일러(F3 원그래프와 같은 것)를 화면에 그리지 않고 켜서 프레임 안 시간을 단계별로 잼 (-Diridium.bench 일 때만) */
@Mixin(Minecraft.class)
public abstract class BenchProfilerMixin {
    @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/DebugScreenOverlay;showProfilerChart()Z"))
    private boolean iridium$benchProfiler(DebugScreenOverlay overlay, Operation<Boolean> original) {
        return original.call(overlay) || Bench.profiling;
    }
}
