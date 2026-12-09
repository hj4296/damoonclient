package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
//#if MC >= 1.21.2
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
//#endif
//#if MC < 1.21.4
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#endif
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 빠른 그리기 엔진: 멀리(16블록 넘게) 있는 떨어진 아이템 더미는 겹쳐 그리는 모델(최대 5개)을 하나만 그림.
 * 원래 게임이 개수를 정하는 곳이 버전마다 달라서 그곳에 맞춰 넣음.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
//#if MC >= 1.21.4
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V", at = @At("TAIL"))
    private void damoon$fewer(ItemEntity entity, ItemEntityRenderState state, float partialTicks, CallbackInfo ci) {
        state.count = Perf.itemModels(state.count, state.distanceToCameraSq);
    }
//#else
    /** 지금 그리는 아이템까지 거리의 제곱 (그리기는 한 스레드에서만 함) */
    @Unique
    private static double damoon$dist2;

//#if MC >= 1.21.2
    @Inject(method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"))
    private void damoon$where(ItemEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, CallbackInfo ci) {
        damoon$dist2 = state.distanceToCameraSq;
    }
//#elseif MC >= 1.15
    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"))
    private void damoon$where(ItemEntity entity, float yaw, float partialTicks, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, CallbackInfo ci) {
        damoon$dist2 = Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(entity);
    }
//#else
    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;DDDFF)V", at = @At("HEAD"))
    private void damoon$where(ItemEntity entity, double x, double y, double z, float yaw, float partialTicks, CallbackInfo ci) {
        damoon$dist2 = x * x + y * y + z * z;
    }
//#endif

//#if MC >= 1.20.5
    @Inject(method = "getRenderedAmount", at = @At("RETURN"), cancellable = true)
    private static void damoon$fewer(int count, CallbackInfoReturnable<Integer> cir) {
//#else
    @Inject(method = "getRenderAmount", at = @At("RETURN"), cancellable = true)
    private void damoon$fewer(net.minecraft.world.item.ItemStack stack, CallbackInfoReturnable<Integer> cir) {
//#endif
        int n = Perf.itemModels(cir.getReturnValueI(), damoon$dist2);
        if (n != cir.getReturnValueI()) cir.setReturnValue(n);
    }
//#endif
}
