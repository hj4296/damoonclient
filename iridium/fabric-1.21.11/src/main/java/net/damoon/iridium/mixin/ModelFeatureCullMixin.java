package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.ModelFaceCull;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 몹 모델을 그 몹의 렌더 타입으로 그리는 첫 호출에서만 뒷면 건너뛰기를 켬 (윤곽선·부서짐 표시는 그대로) */
@Mixin(ModelFeatureRenderer.class)
public abstract class ModelFeatureCullMixin {
    @WrapOperation(method = "renderModel", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void iridium$cullMain(Model<?> model, PoseStack poseStack, VertexConsumer consumer, int light, int overlay, int color,
                                  Operation<Void> original, @Local(argsOnly = true) RenderType renderType) {
        Thread prev = ModelFaceCull.begin(renderType.pipeline().isCull());
        try {
            original.call(model, poseStack, consumer, light, overlay, color);
        } finally {
            ModelFaceCull.end(prev);
        }
    }
}
