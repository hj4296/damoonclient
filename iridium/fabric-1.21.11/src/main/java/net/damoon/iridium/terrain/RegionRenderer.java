package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import net.minecraft.core.SectionPos;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;

/**
 * 불투명·컷아웃 지형을 구역 단위로 모아 그림 (조각마다 따로 그리던 것을 구역마다 한 번으로).
 *
 * 흐름:
 *  1. 청크 빌드 스레드: 정점 위치를 구역 원점 기준으로 바꿔 둠 (bake)
 *  2. 업로드(렌더 스레드): 조각마다 GL 버퍼를 만드는 대신 구역 버퍼에 자리를 받아 씀 (upload)
 *  3. 그리기 준비: 보이는 조각을 구역별로 모으고(collect), 구역마다 그리기 하나를 만듦(finish)
 *  4. 그리기: GlCommandEncoderMixin 이 구역의 조각들을 glMultiDrawElementsBaseVertex 한 번으로 그림
 */
public final class RegionRenderer {
    private RegionRenderer() {}

    private static final ChunkSectionLayer[] LAYERS = {ChunkSectionLayer.SOLID, ChunkSectionLayer.CUTOUT};
    @SuppressWarnings("unchecked")
    private static final Long2ObjectOpenHashMap<RegionArena>[] ARENAS = new Long2ObjectOpenHashMap[]{new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>()};
    private static final ConcurrentLinkedQueue<ArenaSlice> FREE_LATER = new ConcurrentLinkedQueue<>();

    /** 통계 (설정 화면) */
    public static int STATS_RESIZES, lastRegionDraws, lastSectionsBatched;
    private static int regionDraws, sectionsBatched;
    /** 구역으로 묶지 않고 바닐라처럼 조각마다 그린 것 (층별 그리기 수 / 사각형 수) */
    public static final int[] vanillaDraws = new int[4], vanillaQuads = new int[4], lastVanillaDraws = new int[4], lastVanillaQuads = new int[4];

    /** 가려서 통째로 뺀 반투명·실 층 (그리기 수 / 사각형 수) */
    public static final int[] hiddenDraws = new int[4], hiddenQuads = new int[4], lastHiddenDraws = new int[4], lastHiddenQuads = new int[4];

    public static void countHiddenLayer(ChunkSectionLayer layer, int quads) {
        hiddenDraws[layer.ordinal()]++;
        hiddenQuads[layer.ordinal()] += quads;
    }

    public static void countVanilla(ChunkSectionLayer layer, int quads) {
        vanillaDraws[layer.ordinal()]++;
        vanillaQuads[layer.ordinal()] += quads;
    }

    public static int layerIndex(ChunkSectionLayer layer) {
        return layer == ChunkSectionLayer.SOLID ? 0 : layer == ChunkSectionLayer.CUTOUT ? 1 : -1;
    }

    // ---------------------------------------------------------------- 1. 빌드 스레드

    /** 정점 위치에 (조각 원점 - 구역 원점) 을 더함. 사각형 정점 형식(BLOCK)의 위치는 float 3개 */
    public static void bake(ByteBuffer vertices, int stride, int posOffset, int vertexCount, SectionPos pos) {
        float ox = (pos.x() & 7) << 4, oy = (pos.y() & 3) << 4, oz = (pos.z() & 7) << 4;
        if (ox == 0 && oy == 0 && oz == 0) return;
        long base = org.lwjgl.system.MemoryUtil.memAddress(vertices) + posOffset;
        for (int i = 0; i < vertexCount; i++) {
            long p = base + (long) i * stride;
            org.lwjgl.system.MemoryUtil.memPutFloat(p, org.lwjgl.system.MemoryUtil.memGetFloat(p) + ox);
            org.lwjgl.system.MemoryUtil.memPutFloat(p + 4, org.lwjgl.system.MemoryUtil.memGetFloat(p + 4) + oy);
            org.lwjgl.system.MemoryUtil.memPutFloat(p + 8, org.lwjgl.system.MemoryUtil.memGetFloat(p + 8) + oz);
        }
    }

    // ---------------------------------------------------------------- 2. 업로드

    public static ArenaSlice upload(ChunkSectionLayer layer, long sectionNode, ByteBuffer data) {
        drainFrees();
        int li = layerIndex(layer);
        int rx = SectionPos.x(sectionNode) >> 3, ry = SectionPos.y(sectionNode) >> 2, rz = SectionPos.z(sectionNode) >> 3;
        long key = SectionPos.asLong(rx, ry, rz);
        RegionArena arena = ARENAS[li].get(key);
        if (arena == null) {
            arena = new RegionArena(layer, key, rx, ry, rz);
            ARENAS[li].put(key, arena);
        }
        return arena.allocate(data);
    }

    public static void rewrite(ArenaSlice slice, ByteBuffer data) {
        slice.arena.write(slice, data);
    }

    static void freeLater(ArenaSlice slice) {
        FREE_LATER.add(slice);
    }

    private static void drainFrees() {
        ArenaSlice s;
        while ((s = FREE_LATER.poll()) != null) s.arena.free(s);
    }

    static void arenaEmptied(RegionArena arena) {
        int li = layerIndex(arena.layer);
        if (ARENAS[li].get(arena.key) == arena) ARENAS[li].remove(arena.key);
        arena.close();
    }

    public static int arenaCount() {
        return ARENAS[0].size() + ARENAS[1].size();
    }

    public static long bytesLive() {
        long n = 0;
        for (Long2ObjectOpenHashMap<RegionArena> m : ARENAS) for (RegionArena a : m.values()) n += a.bytesLive();
        return n;
    }

    // ---------------------------------------------------------------- 3. 그리기 준비

    /** 한 구역에서 이번 프레임에 그릴 범위들 (인덱스 단위 first/count, 정점 시작 base) */
    static final class Batch {
        int n;
        int[] first = new int[64], count = new int[64], base = new int[64];
        int maxIndex;

        void add(int f, int c, int b) {
            if (c <= 0) return;
            if (n == first.length) {
                int len = n * 2;
                first = Arrays.copyOf(first, len);
                count = Arrays.copyOf(count, len);
                base = Arrays.copyOf(base, len);
            }
            first[n] = f;
            count[n] = c;
            base[n] = b;
            n++;
            if (f + c > maxIndex) maxIndex = f + c;
        }
    }

    private static int frame;
    @SuppressWarnings("unchecked")
    private static final List<RegionArena>[] touched = new List[]{new ArrayList<>(), new ArrayList<>()};
    /** 서서히 나타나는 중인 조각 (투명도가 조각마다 달라 따로 그림) */
    private static final List<Fading> fading = new ArrayList<>();
    private static int frameMaxIndex;
    private static final int[] tmpFirst = new int[8], tmpCount = new int[8];

    private record Fading(int layer, RegionArena arena, Batch batch, float visibility) {}

    public static void beginFrame() {
        if (net.damoon.iridium.bench.Bench.active()) net.damoon.iridium.bench.OcclusionProbe.beginFrame();
        frame++;
        touched[0].clear();
        touched[1].clear();
        fading.clear();
        frameMaxIndex = 0;
        lastRegionDraws = regionDraws;
        lastSectionsBatched = sectionsBatched;
        regionDraws = sectionsBatched = 0;
        System.arraycopy(vanillaDraws, 0, lastVanillaDraws, 0, 4);
        System.arraycopy(vanillaQuads, 0, lastVanillaQuads, 0, 4);
        java.util.Arrays.fill(vanillaDraws, 0);
        java.util.Arrays.fill(vanillaQuads, 0);
        System.arraycopy(hiddenDraws, 0, lastHiddenDraws, 0, 4);
        System.arraycopy(hiddenQuads, 0, lastHiddenQuads, 0, 4);
        java.util.Arrays.fill(hiddenDraws, 0);
        java.util.Arrays.fill(hiddenQuads, 0);
        drainFrees();
    }

    /**
     * 보이는 조각 하나의 한 층을 구역 목록에 넣음.
     * @param rx ry rz 카메라 위치 - 조각 원점 (면 방향 거르기용)
     */
    public static void collect(ChunkSectionLayer layer, SectionBuffers buffers, ArenaSlice slice, double rx, double ry, double rz, float visibility) {
        int li = layerIndex(layer);
        int indexCount = buffers.getIndexCount();
        if (indexCount > frameMaxIndex) frameMaxIndex = indexCount;
        int baseVertex = (int) (slice.offset / com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK.getVertexSize());
        Batch batch;
        if (visibility < 1.0f) {
            batch = new Batch();
            fading.add(new Fading(li, slice.arena, batch, visibility));
        } else {
            RegionArena arena = slice.arena;
            if (arena.frame != frame) {
                arena.frame = frame;
                if (arena.batch == null) arena.batch = new Batch();
                arena.batch.n = 0;
                arena.batch.maxIndex = 0;
                touched[li].add(arena);
            }
            batch = arena.batch;
        }
        sectionsBatched++;
        FaceData fd = ((FaceHolder) (Object) buffers).iridium$faces();
        if (fd != null && net.damoon.iridium.IridiumConfig.INSTANCE.faceCullingActive() && fd.start[FaceData.GROUPS] * 6 == indexCount) {
            int mask = FaceCulling.visibleMask(fd, rx, ry, rz);
            mask = FaceCulling.occlusionMask(fd, mask, (float) -rx, (float) -ry, (float) -rz);
            int n = FaceCulling.ranges(fd, mask, tmpFirst, tmpCount);
            for (int i = 0; i < n; i++) batch.add(tmpFirst[i], tmpCount[i], baseVertex);
        } else {
            batch.add(0, indexCount, baseVertex);
        }
    }

    /** 모은 구역마다 그리기를 만들어 바닐라 그리기 목록 끝에 붙임 */
    public static ChunkSectionsToRender finish(ChunkSectionsToRender vanilla, Matrix4fc modelView) {
        int total = touched[0].size() + touched[1].size() + fading.size();
        if (total == 0) return vanilla;
        GpuTextureView atlas = vanilla.textureView();
        int texW = atlas.getWidth(0), texH = atlas.getHeight(0);
        Matrix4f mv = new Matrix4f(modelView);
        DynamicUniforms.ChunkSectionInfo[] infos = new DynamicUniforms.ChunkSectionInfo[total];
        int k = 0;
        for (int li = 0; li < 2; li++) {
            for (RegionArena a : touched[li]) infos[k++] = new DynamicUniforms.ChunkSectionInfo(mv, a.originX, a.originY, a.originZ, 1.0f, texW, texH);
        }
        for (Fading f : fading) {
            infos[k++] = new DynamicUniforms.ChunkSectionInfo(mv, f.arena.originX, f.arena.originY, f.arena.originZ, f.visibility, texW, texH);
        }
        GpuBufferSlice[] ubos = RenderSystem.getDynamicUniforms().writeChunkSections(infos);
        k = 0;
        for (int li = 0; li < 2; li++) {
            List<RenderPass.Draw<GpuBufferSlice[]>> list = vanilla.drawsPerLayer().get(LAYERS[li]);
            for (RegionArena a : touched[li]) {
                GpuBufferSlice ubo = ubos[k++];
                Batch b = a.batch;
                if (b.n == 0 || a.buffer() == null) continue;
                list.add(new RenderPass.Draw<>(0, a.buffer(), null, null, b.first[0], b.count[0], new RegionDraw(ubo, copy(b), li)));
                regionDraws++;
            }
        }
        for (Fading f : fading) {
            GpuBufferSlice ubo = ubos[k++];
            if (f.batch.n == 0 || f.arena.buffer() == null) continue;
            vanilla.drawsPerLayer().get(LAYERS[f.layer]).add(new RenderPass.Draw<>(0, f.arena.buffer(), null, null, f.batch.first[0], f.batch.count[0], new RegionDraw(ubo, f.batch, f.layer)));
            regionDraws++;
        }
        int maxIndex = Math.max(vanilla.maxIndicesRequired(), frameMaxIndex);
        if (maxIndex == vanilla.maxIndicesRequired()) return vanilla;
        return new ChunkSectionsToRender(vanilla.textureView(), vanilla.drawsPerLayer(), maxIndex, vanilla.chunkSectionInfos());
    }

    private static Batch copy(Batch b) {
        Batch c = new Batch();
        c.n = b.n;
        c.first = Arrays.copyOf(b.first, b.n);
        c.count = Arrays.copyOf(b.count, b.n);
        c.base = Arrays.copyOf(b.base, b.n);
        c.maxIndex = b.maxIndex;
        return c;
    }

    // ---------------------------------------------------------------- 4. 그리기

    /** 구역 그리기: 유니폼(구역 원점)을 올리고, 그릴 범위 목록을 들고 감 */
    public static final class RegionDraw implements BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> {
        private final GpuBufferSlice ubo;
        public final int n;
        public final int[] first, count, base;
        /** 0 불투명, 1 컷아웃 */
        public final int layer;

        RegionDraw(GpuBufferSlice ubo, Batch b, int layer) {
            this.ubo = ubo;
            this.layer = layer;
            this.n = b.n;
            this.first = b.first;
            this.count = b.count;
            this.base = b.base;
        }

        @Override
        public void accept(GpuBufferSlice[] slices, RenderPass.UniformUploader uploader) {
            uploader.upload("ChunkSection", ubo);
        }
    }
}
