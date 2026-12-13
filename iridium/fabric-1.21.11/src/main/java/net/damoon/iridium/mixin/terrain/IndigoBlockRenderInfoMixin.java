package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.damoon.iridium.terrain.LeafCulling;
import net.fabricmc.fabric.impl.client.indigo.renderer.render.BlockRenderInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fabric API(Indigo)가 지형 블록을 그릴 때의 나뭇잎 안쪽 면 건너뛰기.
 * Fabric API 안쪽 클래스라 이름이 바뀌면 IridiumMixinPlugin 이 이 믹스인을 건너뜀.
 */
@Mixin(value = BlockRenderInfo.class, remap = false)
public abstract class IndigoBlockRenderInfoMixin {
    @Shadow public BlockAndTintGetter blockView;
    @Shadow public BlockPos blockPos;

    @WrapOperation(method = "shouldDrawSide", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;shouldRenderFace(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Z", remap = true))
    private boolean iridium$leafCulling(BlockState state, BlockState neighbor, Direction side, Operation<Boolean> original) {
        if (!original.call(state, neighbor, side)) return false;
        return !LeafCulling.cullFrom(blockView, state, neighbor, blockPos, side);
    }
}
