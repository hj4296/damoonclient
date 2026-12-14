package net.damoon.iridium.mixin.terrain;

import net.damoon.iridium.terrain.DepthCulling;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 지형에 완전히 가려진 블록 엔티티(상자·표지판 등)는 건너뜀 (멀리서도 보이게 만든 신호기 등 전역 목록은 그대로).
 * 블록 엔티티마다 프레임마다 불리므로 감싸기 객체를 만들지 않는 방식으로 붙음. 우선순위를 낮춰서, 다른 모드가 같은 자리를 바꾸면
 * 그쪽을 남기고 이쪽은 빠짐 (그때는 가림 거르기만 안 될 뿐 바닐라대로).
 */
@Mixin(value = LevelRenderer.class, priority = 500)
public abstract class LevelRendererBlockEntityCullMixin {
    @Unique private static double iridium$camX, iridium$camY, iridium$camZ;

    @Inject(method = "extractVisibleBlockEntities", at = @At("HEAD"), require = 0)
    private void iridium$camera(Camera camera, float partialTick, LevelRenderState state, CallbackInfo ci) {
        Vec3 cam = camera.position();
        iridium$camX = cam.x;
        iridium$camY = cam.y;
        iridium$camZ = cam.z;
    }

    @Redirect(method = "extractVisibleBlockEntities", require = 0, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"))
    private BlockEntityRenderState iridium$blockEntityOcclusion(BlockEntityRenderDispatcher dispatcher, BlockEntity be, float partialTick,
                                                             ModelFeatureRenderer.CrumblingOverlay crumbling) {
        if (DepthCulling.blockEntityHidden(be, iridium$camX, iridium$camY, iridium$camZ)) return null;
        return dispatcher.tryExtractRenderState(be, partialTick, crumbling);
    }
}
