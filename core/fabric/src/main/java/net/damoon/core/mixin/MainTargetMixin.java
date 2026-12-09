package net.damoon.core.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.damoon.core.RenderScaler;
//#if MC >= 26.2
import net.minecraft.client.renderer.GameRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Redirect;
//#else
import net.minecraft.client.Minecraft;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 렌더 해상도 자동 조절: 월드를 그리는 동안에는 게임의 화면 버퍼 대신 작은 버퍼를 돌려줌 */
//#if MC >= 26.2
// 26.2부터 화면 버퍼는 GameRenderer 가 들고 있고, GameRenderer 안에서는 필드를 바로 읽음
@Mixin(GameRenderer.class)
public abstract class MainTargetMixin {
    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void damoon$scaledTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget t = RenderScaler.target();
        if (t != null) cir.setReturnValue(t);
    }

    /** GameRenderer 안에서 월드·손을 그리며 화면 버퍼를 바로 읽는 곳 (월드를 그리는 동안에만 작은 버퍼로) */
//#if MC >= 26.3
    @Redirect(method = {"render3dHud", "renderItemInHand", "integrate3DHudDepth"}, at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;", opcode = Opcodes.GETFIELD))
//#else
    @Redirect(method = "renderLevel", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;", opcode = Opcodes.GETFIELD))
//#endif
    private RenderTarget damoon$levelTarget(GameRenderer self) {
        RenderTarget t = RenderScaler.target();
        return t != null ? t : mainRenderTarget;
    }
}
//#else
@Mixin(Minecraft.class)
public abstract class MainTargetMixin {
    @Inject(method = "getMainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void damoon$scaledTarget(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget t = RenderScaler.target();
        if (t != null) cir.setReturnValue(t);
    }
}
//#endif
