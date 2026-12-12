package net.damoon.iridium.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.damoon.iridium.IridiumConfig;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다른 창을 보고 있을 때(게임 창이 포커스를 잃었을 때) FPS를 낮춰 CPU·GPU·배터리를 아낌 */
@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void iridium$unfocused(CallbackInfoReturnable<Integer> cir) {
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        if (cfg.unfocusedFpsActive() && !this.minecraft.isWindowActive()) {
            cir.setReturnValue(Math.min(cir.getReturnValueI(), cfg.unfocusedFps));
        }
    }
}
