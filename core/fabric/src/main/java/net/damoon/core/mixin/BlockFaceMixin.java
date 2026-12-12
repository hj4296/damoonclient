//#if MC < 1.21.2
package net.damoon.core.mixin;

import net.damoon.core.Leaves;
import net.damoon.core.common.Perf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 나뭇잎 최적화 (Leaves 참고): 1.21.2 전에는 블록 면을 그릴지 Block.shouldRenderFace 가 위치와 함께 정함.
 * 나뭇잎이 비칠 때 두 겹 안쪽 면을 빼는 일 (불투명할 때는 SkipRenderingMixin 이 먼저 뺌)
 */
@Mixin(Block.class)
public abstract class BlockFaceMixin {
//#if MC < 1.17
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void damoon$leaves(BlockState state, BlockGetter level, BlockPos pos, Direction dir, CallbackInfoReturnable<Boolean> cir) {
        if (!Perf.leaves || !Leaves.leaf(state)) return;
        BlockPos next = pos.relative(dir);
        if (!Leaves.leaf(level.getBlockState(next))) return;
        if (!Leaves.seeThrough() || !Leaves.atEdge(pos, dir) && Leaves.leaf(level.getBlockState(next.relative(dir)))) cir.setReturnValue(false);
    }
//#else
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void damoon$leaves(BlockState state, BlockGetter level, BlockPos pos, Direction dir, BlockPos next, CallbackInfoReturnable<Boolean> cir) {
        if (!Perf.leaves || !Leaves.leaf(state)) return;
        if (!Leaves.leaf(level.getBlockState(next))) return;
//#if MC < 1.18
        if (!Leaves.seeThrough() || !Leaves.atEdge(pos, dir) && Leaves.leaf(level.getBlockState(next.relative(dir)))) cir.setReturnValue(false);
//#else
        if (!Leaves.seeThrough() || Leaves.leaf(level.getBlockState(next.relative(dir)))) cir.setReturnValue(false);
//#endif
    }
//#endif
}
//#endif
