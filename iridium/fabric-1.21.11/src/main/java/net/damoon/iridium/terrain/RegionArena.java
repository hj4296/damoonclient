package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

import java.nio.ByteBuffer;

/**
 * 구역(가로 16 x 높이 32 x 세로 16 조각 = 256x512x256 블록) 하나, 층 하나의 정점을 모두 담는 GL 버퍼.
 * 조각마다 버퍼를 따로 두면 그릴 때 조각마다 버퍼를 바꿔 끼우고 따로 그려야 하지만,
 * 한 버퍼에 모아 두면 구역 전체를 그리기 명령 한 번(glMultiDrawElementsBaseVertex)으로 그릴 수 있음.
 *
 * 자리 나누기: 지운 조각 자리(빈틈)를 기억해 두었다가 크기가 맞는 가장 작은 빈틈에 다시 씀. 맞는 빈틈이 없으면 끝에 이어 붙임.
 * 끝까지 차면: 살아 있는 데이터가 많으면 두 배 버퍼로 통째로 한 번에 복사(자리 그대로), 빈틈이 많으면 살아 있는 조각만
 * 빈틈없이 옮겨 담음 (모두 그래픽 카드 안에서 복사). 모든 작업은 렌더 스레드에서만.
 */
public final class RegionArena {
    private static final int USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC;
    private static final int USAGE_INDEX = GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC;
    private static final long MIN_CAPACITY = 64 * 1024;

    final ChunkSectionLayer layer;
    final long key;
    /** 인덱스 버퍼(반투명 조각의 정렬된 인덱스)인지, 정점 버퍼인지 */
    final boolean index;
    /** 구역 원점 (블록 좌표) */
    public final int originX, originY, originZ;

    private GpuBuffer buffer;
    private long capacity;
    private long top;
    private long live;
    private final java.util.HashSet<ArenaSlice> slices = new java.util.HashSet<>();
    /** 빈틈: 시작 위치 → 크기 (이웃한 빈틈은 합쳐 둠, 끝(top)에 닿은 빈틈은 top 을 줄임) */
    private final java.util.TreeMap<Long, Long> holes = new java.util.TreeMap<>();

    // 프레임마다 그릴 목록 (RegionRenderer 가 채움)
    int frame = -1;
    RegionRenderer.Batch batch;

    RegionArena(ChunkSectionLayer layer, long key, int rx, int ry, int rz, boolean index) {
        this.layer = layer;
        this.key = key;
        this.index = index;
        this.originX = rx << (RegionRenderer.RSX + 4);
        this.originY = ry << (RegionRenderer.RSY + 4);
        this.originZ = rz << (RegionRenderer.RSZ + 4);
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
        long off = takeHole(size);
        if (off < 0) {
            ensure(size);
            off = top;
            top += size;
        }
        ArenaSlice slice = new ArenaSlice(this, off, size);
        live += size;
        slices.add(slice);
        write(slice, data);
        return slice;
    }

    /**
     * 자리에 데이터를 써 넣음 (데이터가 자리보다 작거나 같을 때).
     * 한 번도 쓴 적 없는 곳(끝 너머)은 바로 쓰고, 예전에 쓴 곳(빈틈·다시 쓰기)은 임시 버퍼에 쓴 뒤 그래픽 카드 안에서 복사함:
     * 그려지고 있는 버퍼의 쓴 적 있는 곳에 바로 쓰면 드라이버가 그래픽 카드를 기다리거나(멈춤) 일부 드라이버는 잘못 동작함
     */
    void write(ArenaSlice slice, ByteBuffer data) {
        long n = data.remaining();
        if (n == 0) return;
        CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
        if (slice.offset >= written) {
            enc.writeToBuffer(buffer.slice(slice.offset, n), data);
        } else {
            GpuBuffer staging = RenderSystem.getDevice().createBuffer(() -> "Iridium upload", GpuBuffer.USAGE_COPY_SRC, data);
            enc.copyToBuffer(staging.slice(0, n), buffer.slice(slice.offset, n));
            staging.close();
        }
        written = Math.max(written, slice.offset + n);
    }

    /** 이 GL 버퍼에서 한 번이라도 쓴 곳의 끝 (그 뒤는 그래픽 카드가 아직 안 읽은 곳) */
    private long written;

    void free(ArenaSlice slice) {
        if (slices.remove(slice)) {
            OcclusionCuller.bumpEpoch();
            live -= slice.size();
            if (slices.isEmpty()) {
                top = 0;
                holes.clear();
                RegionRenderer.arenaEmptied(this);
            } else {
                addHole(slice.offset, slice.size());
            }
        }
    }

    /** 크기가 맞는 가장 작은 빈틈을 씀. 없으면 -1 */
    private long takeHole(long size) {
        if (size <= 0 || holes.isEmpty() || buffer == null) return -1;
        long bestOff = -1, bestSize = Long.MAX_VALUE;
        for (java.util.Map.Entry<Long, Long> e : holes.entrySet()) {
            long hs = e.getValue();
            if (hs >= size && hs < bestSize) {
                bestOff = e.getKey();
                bestSize = hs;
                if (hs == size) break;
            }
        }
        if (bestOff < 0) return -1;
        holes.remove(bestOff);
        if (bestSize > size) holes.put(bestOff + size, bestSize - size);
        return bestOff;
    }

    /** 지운 자리를 빈틈으로 (앞뒤 빈틈과 합치고, 끝에 닿으면 끝을 당김) */
    private void addHole(long off, long size) {
        if (size <= 0) return;
        java.util.Map.Entry<Long, Long> prev = holes.lowerEntry(off);
        if (prev != null && prev.getKey() + prev.getValue() == off) {
            off = prev.getKey();
            size += prev.getValue();
            holes.remove(off);
        }
        Long next = holes.remove(off + size);
        if (next != null) size += next;
        if (off + size == top) top = off;
        else holes.put(off, size);
    }

    void close() {
        OcclusionCuller.bumpEpoch();
        if (buffer != null) buffer.close();
        buffer = null;
        capacity = top = live = written = 0;
        holes.clear();
    }

    private void ensure(long size) {
        if (buffer != null && top + size <= capacity) return;
        long need = live + size;
        long newCap = Math.max(MIN_CAPACITY, capacity);
        // 살아 있는 데이터가 절반 넘게 차 있으면 키움 (아니면 같은 크기로 빈틈만 정리)
        while (need * 2 > newCap) newCap *= 2;
        // 너무 비어 있으면 줄임
        while (newCap > MIN_CAPACITY && need * 6 < newCap) newCap /= 2;
        long cap = newCap;
        GpuBuffer next = RenderSystem.getDevice().createBuffer(
                () -> "Iridium region " + layer.label() + (index ? " index " : " ") + originX + "," + originY + "," + originZ, index ? USAGE_INDEX : USAGE, cap);
        long pos = 0;
        if (buffer != null && newCap > capacity && top + size <= newCap) {
            // 키우기만: 지금까지 쓴 곳을 통째로 한 번에 복사 (조각 자리·빈틈 그대로)
            if (top > 0) RenderSystem.getDevice().createCommandEncoder().copyToBuffer(buffer.slice(0, top), next.slice(0, top));
            buffer.close();
            pos = top;
            written = top;
        } else if (buffer != null) {
            CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
            // 빈틈 정리: 살아 있는 조각만 앞에서부터 빈틈없이 옮김 (이어진 자리는 한 번에 복사)
            ArenaSlice[] sorted = slices.toArray(new ArenaSlice[0]);
            java.util.Arrays.sort(sorted, (a, b) -> Long.compare(a.offset, b.offset));
            int i = 0, n = sorted.length;
            while (i < n) {
                ArenaSlice first = sorted[i];
                long srcStart = first.offset, srcEnd = first.offset + first.size();
                int j = i + 1;
                while (j < n && sorted[j].offset == srcEnd) {
                    srcEnd += sorted[j].size();
                    j++;
                }
                long len = srcEnd - srcStart;
                if (len > 0) enc.copyToBuffer(buffer.slice(srcStart, len), next.slice(pos, len));
                long delta = pos - srcStart;
                for (int k = i; k < j; k++) sorted[k].offset += delta;
                pos += len;
                i = j;
            }
            holes.clear();
            buffer.close();
            written = pos;
        } else {
            written = 0;
        }
        buffer = next;
        capacity = newCap;
        OcclusionCuller.bumpEpoch(); // 조각 자리(offset)와 GL 버퍼가 바뀜 → 그릴 목록 다시 만들기
        top = pos;
        RegionRenderer.STATS_RESIZES++;
    }
}
