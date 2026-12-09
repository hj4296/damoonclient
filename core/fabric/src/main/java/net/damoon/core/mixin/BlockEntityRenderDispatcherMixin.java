package net.damoon.core.mixin;

import net.damoon.core.common.Occlusion;
//#if MC >= 1.15 && MC < 1.21.9
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
import net.damoon.core.common.Perf;
//#if MC < 1.21.9
import net.minecraft.client.Camera;
//#endif
//#if MC >= 1.15 && MC < 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
//#if MC >= 1.21.9
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
//#endif
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//#if MC < 1.21.9
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#else
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#endif

/** 다문 최적화: 멀리 있는 상자·표지판·현수막·머리 등은 그리지 않음 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
//#if MC < 1.21.9
    @Shadow public Camera camera;
//#else
    @Shadow private Vec3 cameraPos;
//#endif

//#if MC < 1.15
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FI)V", at = @At("HEAD"), cancellable = true)
    private void damoon$distance(BlockEntity be, float partialTick, int destroyStage, CallbackInfo ci) {
        if (!Perf.blockEntities && !Perf.occludeBlockEntities || camera == null) return;
//#elseif MC < 1.21.9
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void damoon$distance(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (!Perf.blockEntities && !Perf.occludeBlockEntities || camera == null) return;
//#else
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
//#if MC >= 26.2
    private void damoon$distance(BlockEntity be, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling, boolean flag, CallbackInfoReturnable<Object> cir) {
//#else
    private void damoon$distance(BlockEntity be, float partialTick, ModelFeatureRenderer.CrumblingOverlay crumbling, CallbackInfoReturnable<Object> cir) {
//#endif
        if (!Perf.blockEntities && !Perf.occludeBlockEntities || cameraPos == null) return;
//#endif
        if (be instanceof BeaconBlockEntity || be instanceof TheEndGatewayBlockEntity) return;
//#if MC < 1.21.9
        Vec3 c = camera.getPosition();
//#endif
        BlockPos p = be.getBlockPos();
//#if MC < 1.21.9
        double dx = p.getX() + 0.5 - c.x, dy = p.getY() + 0.5 - c.y, dz = p.getZ() + 0.5 - c.z;
        if (Perf.cullBlockEntity(dx * dx + dy * dy + dz * dz) || Perf.occludeBlockEntities && Occlusion.hidden(be)) ci.cancel();
//#else
        double dx = p.getX() + 0.5 - cameraPos.x, dy = p.getY() + 0.5 - cameraPos.y, dz = p.getZ() + 0.5 - cameraPos.z;
        if (Perf.cullBlockEntity(dx * dx + dy * dy + dz * dz) || Perf.occludeBlockEntities && Occlusion.hidden(be)) cir.setReturnValue(null);
//#endif
    }
}
