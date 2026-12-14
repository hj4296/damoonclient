package net.damoon.iridium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.CubeCull;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 몹 모델 부분이 큐브를 그리는 자리에서 뒷면 건너뛰기를 부름. 큐브마다 프레임마다 불리므로, 큐브 쪽 첫머리에 붙일 때처럼
 * 부를 때마다 콜백 객체를 만들지 않게 부르는 쪽을 바꿈 (메모리 정리 끊김 줄이기). 붙지 못하면(다른 모드가 같은 자리를 바꿈) 그냥 바닐라대로 그림.
 */
@Mixin(ModelPart.class)
public abstract class ModelPartCubeMixin {
    @Redirect(method = "compile", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/geom/ModelPart$Cube;compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void iridium$compileCube(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color) {
        if (!((CubeCull) cube).iridium$tryCompile(pose, consumer, light, overlay, color)) cube.compile(pose, consumer, light, overlay, color);
    }
}
