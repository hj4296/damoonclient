package net.damoon.iridium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.damoon.iridium.render.CubeCull;
import net.damoon.iridium.render.ModelFaceCull;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** 몹 모델 큐브: 확실한 뒷면은 쓰지 않음 ({@link ModelFaceCull}). 부르는 쪽은 ModelPartCubeMixin(보통) 또는 ModelCubeInjectMixin(Sodium 있을 때) */
@Mixin(ModelPart.Cube.class)
public abstract class ModelCubeMixin implements CubeCull {
    @Shadow @Final public ModelPart.Polygon[] polygons;
    @Unique private ModelFaceCull.Corners iridium$corners;
    @Unique private boolean iridium$noCorners;

    @Override
    public boolean iridium$tryCompile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color) {
        if (!ModelFaceCull.active()) return false;
        ModelFaceCull.Corners c = this.iridium$corners;
        if (c == null || !c.matches(this.polygons)) {
            if (this.iridium$noCorners && c == null) return false;
            c = ModelFaceCull.Corners.build(this.polygons);
            this.iridium$corners = c;
            this.iridium$noCorners = c == null;
            if (c == null) return false;
        }
        ModelFaceCull.compile(c, this.polygons, pose, consumer, light, overlay, color);
        return true;
    }
}
