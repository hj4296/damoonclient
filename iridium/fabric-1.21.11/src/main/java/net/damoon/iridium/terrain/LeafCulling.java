package net.damoon.iridium.terrain;

import net.damoon.iridium.IridiumConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 나뭇잎 안쪽 면 건너뛰기 (청크 빌드 스레드).
 * 바닐라는 잎이 잎 옆에 있어도 사이의 면을 모두 그려서, 숲에서는 그리는 면의 대부분이 나무 속 면이 됩니다.
 * 잎 → 옆 잎 → 그 너머도 잎(또는 꽉 찬 블록)이면, 그 면은 잎 두 겹을 뚫고 봐야만 보이므로 건너뜁니다.
 * 나무 겉의 면과 잎 한 겹 너머로 보이는 면은 그대로라 겉모습은 거의 같습니다.
 */
public final class LeafCulling {
    private LeafCulling() {}

    private static final ThreadLocal<BlockPos.MutableBlockPos> POS = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    /**
     * @param neighborPos 그리려는 면 바로 옆 블록 위치 (= 블록 위치 + side)
     * @return true면 이 면을 그리지 않음
     */
    public static boolean cull(BlockGetter level, BlockState state, BlockState neighbor, BlockPos neighborPos, Direction side) {
        if (!(state.getBlock() instanceof LeavesBlock) || !(neighbor.getBlock() instanceof LeavesBlock)) return false;
        if (!IridiumConfig.INSTANCE.leafCullingActive()) return false;
        return hides(level.getBlockState(POS.get().setWithOffset(neighborPos, side)));
    }

    /** 블록 자기 위치를 받는 쪽 (Indigo): 두 칸 너머를 봄 */
    public static boolean cullFrom(BlockGetter level, BlockState state, BlockState neighbor, BlockPos blockPos, Direction side) {
        if (!(state.getBlock() instanceof LeavesBlock) || !(neighbor.getBlock() instanceof LeavesBlock)) return false;
        if (!IridiumConfig.INSTANCE.leafCullingActive()) return false;
        BlockPos.MutableBlockPos p = POS.get();
        p.set(blockPos.getX() + 2 * side.getStepX(), blockPos.getY() + 2 * side.getStepY(), blockPos.getZ() + 2 * side.getStepZ());
        return hides(level.getBlockState(p));
    }

    private static boolean hides(BlockState beyond) {
        return beyond.getBlock() instanceof LeavesBlock || beyond.isSolidRender();
    }
}
