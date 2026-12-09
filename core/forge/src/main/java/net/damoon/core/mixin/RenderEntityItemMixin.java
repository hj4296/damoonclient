package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.entity.RenderEntityItem;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 빠른 그리기 엔진: 멀리 있는 떨어진 아이템 더미는 겹쳐 그리는 모델(최대 5개)을 하나만 그림 */
@Mixin(RenderEntityItem.class)
public abstract class RenderEntityItemMixin {
    /** 지금 그리는 아이템까지 거리의 제곱 (doRender 의 x, y, z 는 카메라 기준 위치) */
    @Unique
    private double damoon$dist2;

    @Inject(method = "doRender(Lnet/minecraft/entity/item/EntityItem;DDDFF)V", at = @At("HEAD"))
    private void damoon$where(EntityItem entity, double x, double y, double z, float yaw, float partialTicks, CallbackInfo ci) {
        damoon$dist2 = x * x + y * y + z * z;
    }

//#if MC >= 1.9
    @Inject(method = "getModelCount", at = @At("RETURN"), cancellable = true)
//#else
    @Inject(method = "func_177078_a", at = @At("RETURN"), cancellable = true)
//#endif
    private void damoon$fewer(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        int n = Perf.itemModels(cir.getReturnValueI(), damoon$dist2);
        if (n != cir.getReturnValueI()) cir.setReturnValue(n);
    }
}
