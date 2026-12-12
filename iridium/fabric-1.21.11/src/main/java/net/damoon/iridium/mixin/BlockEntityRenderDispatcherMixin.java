package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.cull.Occlusion;
import net.damoon.iridium.Stats;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 설정한 거리보다 먼 블록 엔티티(상자·표지판·현수막·머리 등)는 그리지 않음 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    /** 바닐라 기본 보이는 거리. 이보다 멀리 보이게 만든 것(신호기 빛줄기 등)은 일부러 그런 것이라 건드리지 않음 */
    private static final int IRIDIUM$VANILLA_VIEW_DISTANCE = 64;

    @WrapOperation(
            method = "tryExtractRenderState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean iridium$distanceCull(BlockEntityRenderer<BlockEntity, ?> renderer, BlockEntity blockEntity, Vec3 camera,
                                         Operation<Boolean> original) {
        if (!original.call(renderer, blockEntity, camera)) return false;
        if (!renderer.shouldRenderOffScreen() && Occlusion.hidden(blockEntity)) return false; // 벽·땅 뒤에 가려짐
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        if (!cfg.blockEntityCullingActive() || renderer.shouldRenderOffScreen()
                || renderer.getViewDistance() > IRIDIUM$VANILLA_VIEW_DISTANCE) {
            return true;
        }
        if (Vec3.atCenterOf(blockEntity.getBlockPos()).closerThan(camera, cfg.blockEntityDistance)) return true;
        Stats.blockEntities++;
        return false;
    }
}
