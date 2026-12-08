package net.damoon.core.mixin;

import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 애니메이션 (1인칭). 1.8 은 아이템을 쓰는 중(칼 막기·먹기·활)에는 휘두르는 진행도를 0 으로 넘겨서
 * 휘두르는 모습이 안 보임. 1.7 처럼 진짜 진행도를 넘겨 줌.
 * renderItemInFirstPerson 안 transformFirstPersonItem 호출 순서: 0 없음, 1 먹기·마시기, 2 막기, 3 활, 4 평소
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Unique
    private static float damoon$partial;

    @Inject(method = "renderItemInFirstPerson", at = @At("HEAD"))
    private void damoon$capture(float partialTicks, CallbackInfo ci) {
        damoon$partial = partialTicks;
    }

    @Unique
    private static float damoon$swing() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer == null ? 0f : mc.thePlayer.getSwingProgress(damoon$partial);
    }

    /** 칼 막으면서 휘두르기 (블록히트) */
    @ModifyArg(method = "renderItemInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 2,
            target = "Lnet/minecraft/client/renderer/ItemRenderer;transformFirstPersonItem(FF)V"))
    private float damoon$blockHit(float swing) {
        return Cfg.onAnd("oldanim", "blockhit") ? damoon$swing() : swing;
    }

    /** 먹는 중 휘두르기 */
    @ModifyArg(method = "renderItemInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/renderer/ItemRenderer;transformFirstPersonItem(FF)V"))
    private float damoon$eatSwing(float swing) {
        return Cfg.onAnd("oldanim", "usingswing") ? damoon$swing() : swing;
    }

    /** 활 당기는 중 휘두르기 */
    @ModifyArg(method = "renderItemInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 3,
            target = "Lnet/minecraft/client/renderer/ItemRenderer;transformFirstPersonItem(FF)V"))
    private float damoon$bowSwing(float swing) {
        return Cfg.onAnd("oldanim", "usingswing") ? damoon$swing() : swing;
    }

    /** 낮은 불꽃 */
    @Inject(method = "renderFireInFirstPerson", at = @At("HEAD"))
    private void damoon$lowFire(float partialTicks, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        if (Cfg.on("lowfire")) GlStateManager.translate(0f, -(float) Cfg.num("lowfire", "height"), 0f);
    }

    @Inject(method = "renderFireInFirstPerson", at = @At("RETURN"))
    private void damoon$lowFireEnd(float partialTicks, CallbackInfo ci) {
        GlStateManager.popMatrix();
    }
}
