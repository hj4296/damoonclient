//#if MC >= 1.15
package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.damoon.core.common.Cfg;
//#if MC < 1.21.4
import net.minecraft.client.Minecraft;
//#else
//#if MC < 26.2
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
//#endif
import net.minecraft.client.renderer.ScreenEffectRenderer;
//#if MC >= 1.21.9
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
//#endif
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

//#if MC >= 26.2
    @Inject(method = "submitFire", at = @At("HEAD"))
//#else
    @Inject(method = "renderFire", at = @At("HEAD"))
//#endif
//#if MC < 1.21.4
    private static void damoon$lowFire(Minecraft mc, PoseStack pose, CallbackInfo ci) {
//#elseif MC < 1.21.9
    private static void damoon$lowFire(PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
//#elseif MC < 26.2
    private static void damoon$lowFire(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
//#else
    private static void damoon$lowFire(PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector nodes, TextureAtlasSprite sprite, CallbackInfo ci) {
//#endif
        damoon$pushed = Cfg.on("lowfire");
        if (!damoon$pushed) return;
        pose.pushPose();
        pose.translate(0.0F, -(float) Cfg.num("lowfire", "height"), 0.0F);
    }

//#if MC >= 26.2
    @Inject(method = "submitFire", at = @At("RETURN"))
//#else
    @Inject(method = "renderFire", at = @At("RETURN"))
//#endif
//#if MC < 1.21.4
    private static void damoon$lowFireEnd(Minecraft mc, PoseStack pose, CallbackInfo ci) {
//#elseif MC < 1.21.9
    private static void damoon$lowFireEnd(PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
//#elseif MC < 26.2
    private static void damoon$lowFireEnd(PoseStack pose, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
//#else
    private static void damoon$lowFireEnd(PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector nodes, TextureAtlasSprite sprite, CallbackInfo ci) {
//#endif
        if (damoon$pushed) pose.popPose();
        damoon$pushed = false;
    }
}
//#endif
