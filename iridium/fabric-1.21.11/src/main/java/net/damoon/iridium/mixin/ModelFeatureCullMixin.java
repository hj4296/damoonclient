package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.ModelFaceCull;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 몹 모델을 그 몹의 렌더 타입으로 그리는 첫 호출에서만 뒷면 건너뛰기를 켬 (윤곽선·부서짐 표시는 그대로).
 * 모델마다 프레임마다 불리므로 감싸기 객체를 만들지 않는 방식으로 붙음. 우선순위를 낮춰서, 다른 모드가 같은 자리를 바꾸면
 * 그쪽을 남기고 이쪽은 빠짐 (그때는 뒷면 건너뛰기만 안 될 뿐 그리기는 바닐라대로).
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 500)
public abstract class ModelFeatureCullMixin {
    @Redirect(method = "renderModel", require = 0, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void iridium$cullMain(Model<?> model, PoseStack poseStack, VertexConsumer consumer, int light, int overlay, int color,
                                  @Local(argsOnly = true) RenderType renderType) {
        Thread prev = ModelFaceCull.begin(renderType.pipeline().isCull());
        try {
            model.renderToBuffer(poseStack, consumer, light, overlay, color);
        } finally {
            ModelFaceCull.end(prev);
        }
    }
}
