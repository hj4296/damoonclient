package net.damoon.core.mixin;

import net.damoon.core.common.Cfg;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 낮은 불꽃: 불이 붙었을 때 화면을 가리는 1인칭 불꽃을 아래로 내림 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
//#if MC >= 1.12
    @Inject(method = "renderFireInFirstPerson", at = @At("HEAD"))
    private void damoon$lowFire(CallbackInfo ci) {
//#else
    @Inject(method = "renderFireInFirstPerson", at = @At("HEAD"))
    private void damoon$lowFire(float partialTicks, CallbackInfo ci) {
//#endif
        GlStateManager.pushMatrix();
        if (Cfg.on("lowfire")) GlStateManager.translate(0f, -(float) Cfg.num("lowfire", "height"), 0f);
    }

//#if MC >= 1.12
    @Inject(method = "renderFireInFirstPerson", at = @At("RETURN"))
    private void damoon$lowFireEnd(CallbackInfo ci) {
//#else
    @Inject(method = "renderFireInFirstPerson", at = @At("RETURN"))
    private void damoon$lowFireEnd(float partialTicks, CallbackInfo ci) {
//#endif
        GlStateManager.popMatrix();
    }
}
