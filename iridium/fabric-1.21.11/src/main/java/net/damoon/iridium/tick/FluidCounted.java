package net.damoon.iridium.tick;

/** 청크 구역(16x16x16)에 물·용암 같은 액체 블록이 몇 개 있는지 (LevelChunkSectionFluidMixin) */
public interface FluidCounted {
    /** 액체가 한 칸이라도 있으면 true. 처음 물어볼 때 한 번 세고, 그 뒤로는 블록이 바뀔 때마다 고쳐 둠 */
    boolean iridium$hasFluid();
}
