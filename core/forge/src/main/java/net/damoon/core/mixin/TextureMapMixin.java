package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.texture.TextureMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 다문 최적화: 물·용암·불 같은 움직이는 텍스처를 몇 틱에 한 번만 갱신 */
@Mixin(TextureMap.class)
public abstract class TextureMapMixin {
    @Unique
    private int damoon$counter;

    @Inject(method = "updateAnimations", at = @At("HEAD"), cancellable = true)
    private void damoon$throttle(CallbackInfo ci) {
        if (!Perf.animtex) return;
        if (++damoon$counter % Perf.animEvery != 0) ci.cancel();
    }
}
