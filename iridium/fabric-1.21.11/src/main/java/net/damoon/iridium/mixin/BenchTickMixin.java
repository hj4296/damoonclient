package net.damoon.iridium.mixin;

import net.damoon.iridium.bench.Bench;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 벤치마크용: 게임 틱 한 번에 걸린 시간 (-Diridium.bench 일 때만 적용) */
@Mixin(Minecraft.class)
public abstract class BenchTickMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void iridium$benchTickStart(CallbackInfo ci) {
        Bench.tickStart();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void iridium$benchTickEnd(CallbackInfo ci) {
        Bench.tickEnd();
    }
}
