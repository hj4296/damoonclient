package net.damoon.iridium.mixin;

import net.damoon.iridium.Stats;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 프레임 경계: 통계 집계용 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void iridium$frameStart(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
        Stats.newFrame();
        net.damoon.iridium.terrain.FaceCulling.newFrame();
    }
}
