package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.block.BlockLeaves;
//#if MC < 1.9
import net.minecraft.block.BlockLeavesBase;
//#else
import net.minecraft.block.state.IBlockState;
//#endif
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 나뭇잎 최적화: 다른 나뭇잎에 가려 안 보이는 나뭇잎 면은 청크에 넣지 않음.
 * 빠른 그래픽(불투명)에서는 나뭇잎끼리 맞닿은 면을 모두 빼고(원래 게임은 같은 종류끼리만 뺌),
 * 멋진 그래픽(비침)에서는 바깥에서 비쳐 보이는 두 겹까지 남기고 그 안쪽만 뺌
 */
//#if MC < 1.9
@Mixin(BlockLeavesBase.class)
//#else
@Mixin(BlockLeaves.class)
//#endif
public abstract class BlockLeavesMixin {
//#if MC < 1.9
    @Shadow protected boolean fancyGraphics;

    /** 1.8.9 는 옆 칸 위치를 넘겨줌 */
    @Inject(method = "shouldSideBeRendered", at = @At("HEAD"), cancellable = true)
    private void damoon$leaves(IBlockAccess world, BlockPos next, EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.leaves && damoon$hidden(world, next, side, fancyGraphics)) cir.setReturnValue(false);
    }
//#else
    @Shadow protected boolean leavesFancy;

    @Inject(method = "shouldSideBeRendered", at = @At("HEAD"), cancellable = true)
    private void damoon$leaves(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.leaves && damoon$hidden(world, pos.offset(side), side, leavesFancy)) cir.setReturnValue(false);
    }
//#endif

    @Unique
    private static boolean damoon$hidden(IBlockAccess world, BlockPos next, EnumFacing side, boolean seeThrough) {
        if (!(world.getBlockState(next).getBlock() instanceof BlockLeaves)) return false;
        return !seeThrough || world.getBlockState(next.offset(side)).getBlock() instanceof BlockLeaves;
    }
}
