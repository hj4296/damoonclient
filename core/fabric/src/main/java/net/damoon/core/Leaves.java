package net.damoon.core;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 나뭇잎 최적화: 다른 나뭇잎에 가려 안 보이는 나뭇잎 면은 청크에 넣지 않음.
 * - 빠른 그래픽(나뭇잎이 불투명): 나뭇잎끼리 맞닿은 면은 어차피 안 보이므로 모두 뺌 (보이는 것이 똑같음)
 * - 멋진 그래픽(나뭇잎이 비침): 바깥에서 비쳐 보이는 두 겹까지는 남기고, 그 안쪽(앞에 나뭇잎이 두 겹 이상 있는 면)만 뺌
 * 청크를 만드는 여러 스레드에서 불림
 */
public final class Leaves {
    private Leaves() {}

    public static boolean leaf(BlockState s) {
        return s.getBlock() instanceof LeavesBlock;
    }

    /**
     * 1.18 전에는 청크를 만들 때 그 청크 칸(16칸)의 한 칸 둘레까지만 블록을 읽어 둠.
     * 이 블록이 그 방향 가장자리에 있으면 두 칸 앞은 읽어 둔 범위 밖이라 보지 않음
     */
    public static boolean atEdge(BlockPos pos, Direction dir) {
        int c = (dir.getStepX() != 0 ? pos.getX() : dir.getStepY() != 0 ? pos.getY() : pos.getZ()) & 15;
        return dir.getStepX() + dir.getStepY() + dir.getStepZ() > 0 ? c == 15 : c == 0;
    }

    /** 나뭇잎이 비쳐 보이게 그리는지 */
    public static boolean seeThrough() {
//#if MC >= 1.21.11
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.options != null && mc.options.cutoutLeaves().get();
//#else
        return Minecraft.useFancyGraphics();
//#endif
    }
}
