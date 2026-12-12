package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

import java.nio.ByteBuffer;
import java.util.ArrayList;

/**
 * 구역(가로 8 x 높이 4 x 세로 8 조각 = 128x64x128 블록) 하나, 층 하나의 정점을 모두 담는 GL 버퍼.
 * 조각마다 버퍼를 따로 두면 그릴 때 조각마다 버퍼를 바꿔 끼우고 따로 그려야 하지만,
 * 한 버퍼에 모아 두면 구역 전체를 그리기 명령 한 번(glMultiDrawElementsBaseVertex)으로 그릴 수 있음.
 *
 * 자리 나누기: 끝에 이어 붙이기만 하고, 꽉 차면 살아 있는 조각만 새 버퍼로 빈틈없이 옮겨 담음(그래픽 카드 안에서 복사).
 * 모든 작업은 렌더 스레드에서만.
 */
public final class RegionArena {
    private static final int USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC;
    private static final long MIN_CAPACITY = 64 * 1024;

    final ChunkSectionLayer layer;
    final long key;
    /** 구역 원점 (블록 좌표) */
    public final int originX, originY, originZ;

    private GpuBuffer buffer;
    private long capacity;
    private long top;
    private long live;
    private final ArrayList<ArenaSlice> slices = new ArrayList<>();

    // 프레임마다 그릴 목록 (RegionRenderer 가 채움)
    int frame = -1;
    RegionRenderer.Batch batch;

    RegionArena(ChunkSectionLayer layer, long key, int rx, int ry, int rz) {
        this.layer = layer;
        this.key = key;
        this.originX = rx << 7;
        this.originY = ry << 6;
        this.originZ = rz << 7;
    }

    public GpuBuffer buffer() {
        return buffer;
    }

    public boolean isEmpty() {
        return slices.isEmpty();
    }

    public long bytesLive() {
        return live;
    }

    public long bytesCapacity() {
        return capacity;
    }

    /** 데이터를 담을 새 자리를 만들고 써 넣음 */
    ArenaSlice allocate(ByteBuffer data) {
        long size = data.remaining();
        ensure(size);
        ArenaSlice slice = new ArenaSlice(this, top, size);
        top += size;
        live += size;
        slices.add(slice);
        write(slice, data);
        return slice;
    }

    /** 이미 있는 자리에 다시 써 넣음 (데이터가 자리보다 작거나 같을 때) */
    void write(ArenaSlice slice, ByteBuffer data) {
        if (data.remaining() == 0) return;
        CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
        enc.writeToBuffer(buffer.slice(slice.offset, data.remaining()), data);
    }

    void free(ArenaSlice slice) {
        if (slices.remove(slice)) {
            live -= slice.size();
            if (slices.isEmpty()) {
                top = 0;
                RegionRenderer.arenaEmptied(this);
            } else if (slice.offset + slice.size() == top) {
                top = slice.offset; // 마지막 자리면 바로 되돌림
            }
        }
    }

    void close() {
        if (buffer != null) buffer.close();
        buffer = null;
        capacity = top = live = 0;
    }

    private void ensure(long size) {
        if (buffer != null && top + size <= capacity) return;
        long need = live + size;
        long newCap = Math.max(MIN_CAPACITY, capacity);
        // 살아 있는 데이터가 절반 넘게 차 있으면 키움 (아니면 같은 크기로 빈틈만 정리)
        while (need * 2 > newCap) newCap *= 2;
        // 너무 비어 있으면 줄임
        while (newCap > MIN_CAPACITY && need * 6 < newCap) newCap /= 2;
        GpuBuffer next = RenderSystem.getDevice().createBuffer(
                () -> "Iridium region " + layer.label() + " " + originX + "," + originY + "," + originZ, USAGE, newCap);
        long pos = 0;
        if (buffer != null) {
            CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
            // 이어진 자리는 한 번에 복사
            slices.sort((a, b) -> Long.compare(a.offset, b.offset));
            int i = 0, n = slices.size();
            while (i < n) {
                ArenaSlice first = slices.get(i);
                long srcStart = first.offset, srcEnd = first.offset + first.size();
                int j = i + 1;
                while (j < n && slices.get(j).offset == srcEnd) {
                    srcEnd += slices.get(j).size();
                    j++;
                }
                long len = srcEnd - srcStart;
                if (len > 0) enc.copyToBuffer(buffer.slice(srcStart, len), next.slice(pos, len));
                long delta = pos - srcStart;
                for (int k = i; k < j; k++) slices.get(k).offset += delta;
                pos += len;
                i = j;
            }
            buffer.close();
        }
        buffer = next;
        capacity = newCap;
        top = pos;
        RegionRenderer.STATS_RESIZES++;
    }
}
