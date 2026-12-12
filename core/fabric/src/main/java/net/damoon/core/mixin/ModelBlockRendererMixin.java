//#if MC >= 1.21.5
package net.damoon.core.mixin;

import net.damoon.core.Leaves;
import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
//#if MC >= 26.1
import net.minecraft.client.renderer.block.BlockAndTintGetter;
//#else
import net.minecraft.world.level.BlockAndTintGetter;
//#endif
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 나뭇잎 최적화 (Leaves 참고): 1.21.5 부터는 블록 면을 그릴지 ModelBlockRenderer 가 위치와 함께 정함 */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererMixin {
//#if MC >= 26.1
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private void damoon$leaves(BlockAndTintGetter level, BlockState state, Direction dir, BlockPos next, CallbackInfoReturnable<Boolean> cir) {
        if (!Perf.leaves || !Leaves.leaf(state)) return;
//#else
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void damoon$leaves(BlockAndTintGetter level, BlockState state, boolean cull, Direction dir, BlockPos next, CallbackInfoReturnable<Boolean> cir) {
        if (!cull || !Perf.leaves || !Leaves.leaf(state)) return;
//#endif
        if (!Leaves.leaf(level.getBlockState(next))) return;
        if (!Leaves.seeThrough() || Leaves.leaf(level.getBlockState(next.relative(dir)))) cir.setReturnValue(false);
    }
}
//#endif
