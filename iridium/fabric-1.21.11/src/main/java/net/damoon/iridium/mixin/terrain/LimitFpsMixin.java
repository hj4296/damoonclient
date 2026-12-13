package net.damoon.iridium.mixin.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import net.damoon.iridium.terrain.OcclusionGovernor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** FPS 제한으로 쉰 시간을 재서, 가림 컬링 자동 판단의 프레임 시간에서 뺌 */
@Mixin(RenderSystem.class)
public abstract class LimitFpsMixin {
    @Unique
    private static long iridium$limitStart;

    @Inject(method = "limitDisplayFPS", at = @At("HEAD"))
    private static void iridium$limitStart(int fps, CallbackInfo ci) {
        iridium$limitStart = System.nanoTime();
    }

    @Inject(method = "limitDisplayFPS", at = @At("RETURN"))
    private static void iridium$limitEnd(int fps, CallbackInfo ci) {
        OcclusionGovernor.addSleep(System.nanoTime() - iridium$limitStart);
    }
}
