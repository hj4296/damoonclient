package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 다른 창을 볼 때·메뉴에서는 FPS 를 낮춰 컴퓨터를 쉬게 함 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow public WorldClient theWorld;

    @Inject(method = "getLimitFramerate", at = @At("RETURN"), cancellable = true)
    private void damoon$background(CallbackInfoReturnable<Integer> cir) {
        if (!Perf.bgfps) return;
        int limit = Perf.fpsLimit(cir.getReturnValue(), Display.isActive(), theWorld != null);
        if (limit != cir.getReturnValue()) cir.setReturnValue(limit);
    }
}
