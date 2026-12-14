package net.damoon.iridium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.ModelFaceCull;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 몹 모델 큐브: 확실한 뒷면은 쓰지 않음 ({@link ModelFaceCull}) */
@Mixin(ModelPart.Cube.class)
public abstract class ModelCubeMixin {
    @Shadow @Final public ModelPart.Polygon[] polygons;
    @Unique private ModelFaceCull.Corners iridium$corners;
    @Unique private boolean iridium$noCorners;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void iridium$compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color, CallbackInfo ci) {
        if (!ModelFaceCull.active()) return;
        ModelFaceCull.Corners c = this.iridium$corners;
        if (c == null || !c.matches(this.polygons)) {
            if (this.iridium$noCorners && c == null) return;
            c = ModelFaceCull.Corners.build(this.polygons);
            this.iridium$corners = c;
            this.iridium$noCorners = c == null;
            if (c == null) return;
        }
        ModelFaceCull.compile(c, this.polygons, pose, consumer, light, overlay, color);
        ci.cancel();
    }
}
