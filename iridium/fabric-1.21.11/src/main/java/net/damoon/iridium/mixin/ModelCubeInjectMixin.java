package net.damoon.iridium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.CubeCull;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sodium이 있을 때: Sodium도 큐브 그리기 첫머리에 붙으므로 예전처럼 같은 자리에 붙음 (Sodium이 없으면 ModelPartCubeMixin을 씀) */
@Mixin(ModelPart.Cube.class)
public abstract class ModelCubeInjectMixin {
    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void iridium$compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color, CallbackInfo ci) {
        if (((CubeCull) this).iridium$tryCompile(pose, consumer, light, overlay, color)) ci.cancel();
    }
}
