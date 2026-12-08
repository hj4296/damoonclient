package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.damoon.core.common.Cfg;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 낮은 불꽃: 화면을 가리는 불꽃을 아래로 내림 */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @Unique
    private static boolean damoon$pushed;

    @Inject(method = "renderFire", at = @At("HEAD"))
    private static void damoon$lowFire(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
        damoon$pushed = Cfg.on("lowfire");
        if (!damoon$pushed) return;
        pose.pushPose();
        pose.translate(0.0F, -(float) Cfg.num("lowfire", "height"), 0.0F);
    }

    @Inject(method = "renderFire", at = @At("RETURN"))
    private static void damoon$lowFireEnd(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (damoon$pushed) pose.popPose();
        damoon$pushed = false;
    }
}
