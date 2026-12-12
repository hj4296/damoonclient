package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;

/**
 * 구역 버퍼 안의 한 조각 자리. 바닐라 코드에는 그 조각의 "정점 버퍼"처럼 보이게 GpuBuffer 를 흉내 냄.
 * 실제 GL 버퍼는 RegionArena 가 가진 하나뿐이고, 이건 그 안의 위치(offset)와 크기만 들고 있음.
 * 바닐라가 조각을 지우면서 close() 를 부르면 자리를 돌려줌.
 */
public final class ArenaSlice extends GpuBuffer {
    final RegionArena arena;
    /** 구역 버퍼 안의 바이트 위치 (구역 버퍼가 커지거나 정리될 때 바뀜) */
    long offset;
    private boolean closed;

    ArenaSlice(RegionArena arena, long offset, long size) {
        super(USAGE_VERTEX | USAGE_COPY_DST, size);
        this.arena = arena;
        this.offset = offset;
    }

    public RegionArena arena() {
        return arena;
    }

    public long offset() {
        return offset;
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (RenderSystem.isOnRenderThread()) arena.free(this);
        else RegionRenderer.freeLater(this);
    }

    /** 크기 0짜리 자리 표시 (바닐라가 새 버퍼를 만들게 하려고 잠깐 끼워 둠) */
    public static final GpuBuffer EMPTY = new GpuBuffer(USAGE_VERTEX | USAGE_COPY_DST, 0) {
        @Override
        public boolean isClosed() {
            return false;
        }

        @Override
        public void close() {
        }
    };
}
