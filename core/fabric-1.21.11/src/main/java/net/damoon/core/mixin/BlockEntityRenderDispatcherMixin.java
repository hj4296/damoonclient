package net.damoon.core.mixin;

import net.damoon.core.common.Occlusion;
import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 멀리 있는 상자·표지판·현수막·머리 등은 그리지 않음 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Shadow private Vec3 cameraPos;

    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private void damoon$distance(BlockEntity be, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling, CallbackInfoReturnable<Object> cir) {
        if (!Perf.blockEntities && !Perf.occludeBlockEntities || cameraPos == null) return;
        if (be instanceof BeaconBlockEntity || be instanceof TheEndGatewayBlockEntity) return;
        BlockPos p = be.getBlockPos();
        double dx = p.getX() + 0.5 - cameraPos.x, dy = p.getY() + 0.5 - cameraPos.y, dz = p.getZ() + 0.5 - cameraPos.z;
        if (Perf.cullBlockEntity(dx * dx + dy * dy + dz * dz) || Perf.occludeBlockEntities && Occlusion.hidden(be)) cir.setReturnValue(null);
    }
}
