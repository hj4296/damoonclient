//#if MC < 1.21.11
package net.damoon.core.mixin;

import net.damoon.core.Leaves;
import net.damoon.core.common.Perf;
import net.minecraft.core.Direction;
//#if MC >= 1.16
import net.minecraft.world.level.block.state.BlockBehaviour;
//#else
import net.minecraft.world.level.block.Block;
//#endif
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 나뭇잎 최적화 (Leaves 참고): 나뭇잎이 불투명하게 그려질 때 나뭇잎끼리 맞닿은 면은 빼라고 알려 줌.
 * 1.21.11 부터는 원래 게임이 똑같이 함. 소듐도 이 값을 보므로 소듐이 있을 때도 쓰임
 */
//#if MC >= 1.16
@Mixin(BlockBehaviour.class)
//#else
@Mixin(Block.class)
//#endif
public abstract class SkipRenderingMixin {
    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true)
    private void damoon$leaves(BlockState state, BlockState adjacent, Direction dir, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.leaves && (Object) this instanceof LeavesBlock && Leaves.leaf(adjacent) && !Leaves.seeThrough()) cir.setReturnValue(true);
    }
}
//#endif
