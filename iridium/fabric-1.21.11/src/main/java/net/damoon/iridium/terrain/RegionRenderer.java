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
    /**
     * 구역 크기 (조각 수의 2의 거듭제곱 지수): 가로 16 x 높이 32 x 세로 16 조각 = 256x512x256 블록.
     * 구역이 클수록 그리기 명령(구역마다 하나)이 줄어듦. 정점 위치는 구역 원점 기준이라 512 블록 안이면 float 오차가 1/10000 블록보다 작음
     */
    static final int RSX = 4, RSY = 5, RSZ = 4;
    /** 반투명 층도 구역 버퍼에 넣을지 (끄면 반투명은 바닐라처럼 조각마다 그림. 비교용: -Diridium.notranslucentregions=true) */
    public static final boolean TRANSLUCENT_REGIONS = !Boolean.getBoolean("iridium.notranslucentregions");
    /** 정점 구역 버퍼 (0 불투명, 1 컷아웃, 2 반투명), 반투명 인덱스 구역 버퍼 */
    @SuppressWarnings("unchecked")
    private static final Long2ObjectOpenHashMap<RegionArena>[] ARENAS = new Long2ObjectOpenHashMap[]{new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>()};
    private static final Long2ObjectOpenHashMap<RegionArena> INDEX_ARENAS = new Long2ObjectOpenHashMap<>();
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

    /** 구역 버퍼에 넣는 층 번호 (0 불투명, 1 컷아웃, 2 반투명), 아니면 -1 */
    public static int layerIndex(ChunkSectionLayer layer) {
        return layer == ChunkSectionLayer.SOLID ? 0 : layer == ChunkSectionLayer.CUTOUT ? 1 : layer == ChunkSectionLayer.TRANSLUCENT && TRANSLUCENT_REGIONS ? 2 : -1;
    }

    // ---------------------------------------------------------------- 1. 빌드 스레드

    /** 정점 위치에 (조각 원점 - 구역 원점) 을 더함. 사각형 정점 형식(BLOCK)의 위치는 float 3개 */
    public static void bake(ByteBuffer vertices, int stride, int posOffset, int vertexCount, SectionPos pos) {
        float ox = (pos.x() & ((1 << RSX) - 1)) << 4, oy = (pos.y() & ((1 << RSY) - 1)) << 4, oz = (pos.z() & ((1 << RSZ) - 1)) << 4;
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
        int rx = SectionPos.x(sectionNode) >> RSX, ry = SectionPos.y(sectionNode) >> RSY, rz = SectionPos.z(sectionNode) >> RSZ;
        long key = SectionPos.asLong(rx, ry, rz);
        RegionArena arena = ARENAS[li].get(key);
        if (arena == null) {
            arena = new RegionArena(layer, key, rx, ry, rz, false);
            ARENAS[li].put(key, arena);
        }
        return arena.allocate(data);
    }

    /** 반투명 조각의 정렬된 인덱스를 구역 인덱스 버퍼에 씀 */
    public static ArenaSlice uploadIndex(long sectionNode, ByteBuffer data) {
        drainFrees();
        int rx = SectionPos.x(sectionNode) >> RSX, ry = SectionPos.y(sectionNode) >> RSY, rz = SectionPos.z(sectionNode) >> RSZ;
        long key = SectionPos.asLong(rx, ry, rz);
        RegionArena arena = INDEX_ARENAS.get(key);
        if (arena == null) {
            arena = new RegionArena(ChunkSectionLayer.TRANSLUCENT, key, rx, ry, rz, true);
            INDEX_ARENAS.put(key, arena);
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
        Long2ObjectOpenHashMap<RegionArena> map = arena.index ? INDEX_ARENAS : ARENAS[arena.layer == ChunkSectionLayer.SOLID ? 0 : arena.layer == ChunkSectionLayer.CUTOUT ? 1 : 2];
        if (map.get(arena.key) == arena) map.remove(arena.key);
        arena.close();
    }

    public static int arenaCount() {
        return ARENAS[0].size() + ARENAS[1].size() + ARENAS[2].size() + INDEX_ARENAS.size();
    }

    public static long bytesLive() {
        long n = 0;
        for (Long2ObjectOpenHashMap<RegionArena> m : ARENAS) for (RegionArena a : m.values()) n += a.bytesLive();
        for (RegionArena a : INDEX_ARENAS.values()) n += a.bytesLive();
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
        transN = 0;
        lastTranslucentGroups = translucentGroups;
        lastTranslucentSections = translucentSections;
        translucentGroups = translucentSections = 0;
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

    // ---------------------------------------------------------------- 3-2. 반투명 (그리는 순서를 지킴)

    /** 통계: 반투명 조각 수, 묶어서 그린 그리기 수 */
    public static int lastTranslucentGroups, lastTranslucentSections;
    private static int translucentGroups, translucentSections;
    // 이번 프레임 반투명 조각 (바닐라 보이는 순서 = 가까운 것부터)
    private static int transN;
    private static com.mojang.blaze3d.buffers.GpuBuffer[] tVb = new com.mojang.blaze3d.buffers.GpuBuffer[64], tIb = new com.mojang.blaze3d.buffers.GpuBuffer[64];
    private static com.mojang.blaze3d.vertex.VertexFormat.IndexType[] tType = new com.mojang.blaze3d.vertex.VertexFormat.IndexType[64];
    private static int[] tFirst = new int[64], tCount = new int[64], tBase = new int[64], tPos = new int[64 * 3];
    private static float[] tVis = new float[64];

    /**
     * 보이는 반투명 조각 하나 (바닐라 보이는 순서대로 부름). 구역 버퍼에 있으면 구역 버퍼·원점으로, 아니면 조각 버퍼·원점으로 넣음.
     * 그릴 때는 바닐라처럼 먼 것부터 그리고, 같은 버퍼·유니폼이 이어지는 조각만 한 번에 묶음 → 화면(섞이는 순서)이 바닐라와 같음
     */
    public static void collectTranslucent(SectionBuffers buffers, int ox, int oy, int oz, float visibility) {
        if (transN == tVis.length) {
            int len = transN * 2;
            tVb = Arrays.copyOf(tVb, len);
            tIb = Arrays.copyOf(tIb, len);
            tType = Arrays.copyOf(tType, len);
            tFirst = Arrays.copyOf(tFirst, len);
            tCount = Arrays.copyOf(tCount, len);
            tBase = Arrays.copyOf(tBase, len);
            tPos = Arrays.copyOf(tPos, len * 3);
            tVis = Arrays.copyOf(tVis, len);
        }
        int i = transN;
        com.mojang.blaze3d.vertex.VertexFormat.IndexType type = buffers.getIndexType();
        if (buffers.getVertexBuffer() instanceof ArenaSlice v && buffers.getIndexBuffer() instanceof ArenaSlice ix) {
            if (v.arena.buffer() == null || ix.arena.buffer() == null) return;
            tVb[i] = v.arena.buffer();
            tIb[i] = ix.arena.buffer();
            tFirst[i] = (int) (ix.offset / type.bytes);
            tBase[i] = (int) (v.offset / com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK.getVertexSize());
            tPos[i * 3] = v.arena.originX;
            tPos[i * 3 + 1] = v.arena.originY;
            tPos[i * 3 + 2] = v.arena.originZ;
        } else {
            if (buffers.getVertexBuffer() instanceof ArenaSlice || buffers.getIndexBuffer() instanceof ArenaSlice) return; // 바뀌는 중 (다음 업로드 전 한두 프레임)
            tVb[i] = buffers.getVertexBuffer();
            tIb[i] = buffers.getIndexBuffer(); // null 이면 그릴 때 바닐라 공용 사각형 인덱스
            if (tIb[i] == null) type = null;
            tFirst[i] = 0;
            tBase[i] = 0;
            tPos[i * 3] = ox;
            tPos[i * 3 + 1] = oy;
            tPos[i * 3 + 2] = oz;
        }
        tType[i] = type;
        tCount[i] = buffers.getIndexCount();
        tVis[i] = visibility;
        transN++;
        translucentSections++;
    }

    /** 이번 프레임 반투명 조각을 먼 것부터 묶어 그리기 하나로. 없으면 null */
    private static TranslucentDraw buildTranslucent(InfoSink sink) {
        if (transN == 0) return null;
        TranslucentDraw td = new TranslucentDraw();
        int lastUbo = -1, lastX = 0, lastY = 0, lastZ = 0;
        boolean lastFull = false;
        for (int i = transN - 1; i >= 0; i--) {
            int x = tPos[i * 3], y = tPos[i * 3 + 1], z = tPos[i * 3 + 2];
            float vis = tVis[i];
            int ubo;
            // 같은 원점·나타나기 정도면 유니폼 칸을 같이 씀 (이어지는 조각만: 대부분 같은 구역이 이어짐)
            if (lastFull && vis >= 1.0f && x == lastX && y == lastY && z == lastZ) {
                ubo = lastUbo;
            } else {
                ubo = sink.add(x, y, z, vis);
                lastUbo = ubo;
                lastX = x;
                lastY = y;
                lastZ = z;
                lastFull = vis >= 1.0f;
            }
            td.add(tVb[i], tIb[i], tType[i], ubo, tFirst[i], tCount[i], tBase[i]);
        }
        translucentGroups += td.groups;
        return td;
    }

    /** 지난 프레임의 그릴 목록을 다시 쓴 프레임: 통계도 지난 값 그대로 */
    public static void reuseStats() {
        translucentGroups = lastTranslucentGroups;
        translucentSections = lastTranslucentSections;
        regionDraws = lastRegionDraws;
        sectionsBatched = lastSectionsBatched;
        System.arraycopy(lastVanillaDraws, 0, vanillaDraws, 0, 4);
        System.arraycopy(lastVanillaQuads, 0, vanillaQuads, 0, 4);
        System.arraycopy(lastHiddenDraws, 0, hiddenDraws, 0, 4);
        System.arraycopy(lastHiddenQuads, 0, hiddenQuads, 0, 4);
    }

    /** 유니폼 한 칸 (구역 원점·나타나기 정도)을 받는 곳 */
    public interface InfoSink {
        int add(int x, int y, int z, float visibility);
    }

    /**
     * 모은 구역마다 그리기를 만들어 층별 목록 끝에 붙임 (ChunkListBuilder).
     * 구역 유니폼은 sink 에 넣고 그 번호로 참조 → 목록을 다음 프레임에 그대로 다시 쓸 수 있음.
     * @return 구역 그리기가 필요로 하는 가장 큰 인덱스 수
     */
    public static int finishInto(java.util.EnumMap<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> perLayer, InfoSink sink) {
        for (int li = 0; li < 2; li++) {
            // 층 하나의 모든 구역을 바닐라 그리기 하나로 (GlCommandEncoderMixin 이 구역마다 연결만 바꿔 가며 직접 그림)
            LayerDraw ld = null;
            for (RegionArena a : touched[li]) {
                Batch b = a.batch;
                if (b.n == 0 || a.buffer() == null) continue;
                int idx = sink.add(a.originX, a.originY, a.originZ, 1.0f);
                if (ld == null) ld = new LayerDraw(li);
                ld.add(a.buffer(), idx, b);
                regionDraws++;
            }
            for (Fading f : fading) {
                if (f.layer != li || f.batch.n == 0 || f.arena.buffer() == null) continue;
                int idx = sink.add(f.arena.originX, f.arena.originY, f.arena.originZ, f.visibility);
                if (ld == null) ld = new LayerDraw(li);
                ld.add(f.arena.buffer(), idx, f.batch);
                regionDraws++;
            }
            if (ld != null) perLayer.get(LAYERS[li]).add(new RenderPass.Draw<>(0, ld.buffers[0], null, null, ld.first[0], ld.count[0], ld));
        }
        TranslucentDraw td = buildTranslucent(sink);
        if (td != null) {
            perLayer.get(ChunkSectionLayer.TRANSLUCENT).add(new RenderPass.Draw<>(0, td.vb[0], td.ib[0], td.type[0], td.first[0], td.count[0], td));
        }
        return frameMaxIndex;
    }

    /** 이번 프레임에 나타나는 중인 반투명 조각이 있는지 */
    private static boolean translucentFading() {
        for (int i = 0; i < transN; i++) if (tVis[i] < 1.0f) return true;
        return false;
    }

    /** 이번 프레임에 나타나는 중인(투명도가 1보다 작은) 구역 조각이 있는지 */
    public static boolean anyFading() {
        return !fading.isEmpty() || translucentFading();
    }

    /**
     * 바닐라 목록 만들기를 그대로 쓰는 경우(이리듐 전체를 끈 비교용·설정을 바꾼 직후): 모은 구역·반투명 조각 그리기를 바닐라 목록 끝에 붙임.
     * 구역 유니폼은 바닐라 유니폼 배열 뒤에 이어 붙임 (그리기는 배열 번호로 참조)
     */
    public static ChunkSectionsToRender finish(ChunkSectionsToRender vanilla, Matrix4fc modelView) {
        int total = touched[0].size() + touched[1].size() + fading.size() + transN;
        if (total == 0) return vanilla;
        GpuTextureView atlas = vanilla.textureView();
        int texW = atlas.getWidth(0), texH = atlas.getHeight(0);
        Matrix4f mv = new Matrix4f(modelView);
        GpuBufferSlice[] base = vanilla.chunkSectionInfos();
        List<DynamicUniforms.ChunkSectionInfo> infos = new ArrayList<>(total);
        int maxIndex = Math.max(vanilla.maxIndicesRequired(), finishInto(vanilla.drawsPerLayer(), (x, y, z, v) -> {
            infos.add(new DynamicUniforms.ChunkSectionInfo(mv, x, y, z, v, texW, texH));
            return base.length + infos.size() - 1;
        }));
        if (infos.isEmpty()) return vanilla;
        GpuBufferSlice[] ours = RenderSystem.getDynamicUniforms().writeChunkSections(infos.toArray(new DynamicUniforms.ChunkSectionInfo[0]));
        GpuBufferSlice[] all = Arrays.copyOf(base, base.length + ours.length);
        System.arraycopy(ours, 0, all, base.length, ours.length);
        return new ChunkSectionsToRender(vanilla.textureView(), vanilla.drawsPerLayer(), maxIndex, all);
    }

    // ---------------------------------------------------------------- 4. 그리기

    /**
     * 층 하나의 모든 구역 그리기 (바닐라 그리기 목록에는 하나로 들어감).
     * 구역 r 의 범위는 [r == 0 ? 0 : rangeEnd[r - 1], rangeEnd[r]) 이고, 유니폼은 이번 프레임 유니폼 배열의 ubo[r] 번째.
     * GlCommandEncoderMixin 이 구역마다 정점 버퍼·유니폼만 바꿔 끼우고 glMultiDrawElementsBaseVertex 한 번으로 그림.
     */
    public static final class LayerDraw implements BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> {
        /** 0 불투명, 1 컷아웃 */
        public final int layer;
        public int regions, ranges;
        public com.mojang.blaze3d.buffers.GpuBuffer[] buffers = new com.mojang.blaze3d.buffers.GpuBuffer[8];
        public int[] ubo = new int[8], rangeEnd = new int[8];
        public int[] first = new int[128], count = new int[128], base = new int[128];
        /** 이번 프레임 유니폼 배열 (그리기 직전 accept 에서 받음) */
        public GpuBufferSlice[] slices;

        LayerDraw(int layer) {
            this.layer = layer;
        }

        void add(com.mojang.blaze3d.buffers.GpuBuffer buffer, int uboIndex, Batch b) {
            if (regions == buffers.length) {
                buffers = Arrays.copyOf(buffers, regions * 2);
                ubo = Arrays.copyOf(ubo, regions * 2);
                rangeEnd = Arrays.copyOf(rangeEnd, regions * 2);
            }
            int need = ranges + b.n;
            if (need > first.length) {
                int len = Math.max(need, first.length * 2);
                first = Arrays.copyOf(first, len);
                count = Arrays.copyOf(count, len);
                base = Arrays.copyOf(base, len);
            }
            System.arraycopy(b.first, 0, first, ranges, b.n);
            System.arraycopy(b.count, 0, count, ranges, b.n);
            System.arraycopy(b.base, 0, base, ranges, b.n);
            ranges = need;
            buffers[regions] = buffer;
            ubo[regions] = uboIndex;
            rangeEnd[regions] = need;
            regions++;
        }

        @Override
        public void accept(GpuBufferSlice[] slices, RenderPass.UniformUploader uploader) {
            this.slices = slices;
            uploader.upload("ChunkSection", slices[ubo[0]]);
        }
    }

    /**
     * 층 하나의 반투명 조각 전부 (바닐라 그리기 목록에는 하나로 들어감). 묶음 g 는 정점 버퍼 vb[g], 인덱스 버퍼 ib[g](형식 type[g]),
     * 유니폼 ubo[g] 를 같이 쓰는 이어진 조각들이고, 범위는 [g == 0 ? 0 : rangeEnd[g - 1], rangeEnd[g]). 먼 것부터 그리는 순서.
     */
    public static final class TranslucentDraw implements BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> {
        public int groups, ranges;
        public com.mojang.blaze3d.buffers.GpuBuffer[] vb = new com.mojang.blaze3d.buffers.GpuBuffer[16], ib = new com.mojang.blaze3d.buffers.GpuBuffer[16];
        public com.mojang.blaze3d.vertex.VertexFormat.IndexType[] type = new com.mojang.blaze3d.vertex.VertexFormat.IndexType[16];
        public int[] ubo = new int[16], rangeEnd = new int[16];
        public int[] first = new int[64], count = new int[64], base = new int[64];
        public GpuBufferSlice[] slices;

        void add(com.mojang.blaze3d.buffers.GpuBuffer v, com.mojang.blaze3d.buffers.GpuBuffer i, com.mojang.blaze3d.vertex.VertexFormat.IndexType t,
                 int u, int f, int c, int b) {
            if (ranges == first.length) {
                int len = ranges * 2;
                first = Arrays.copyOf(first, len);
                count = Arrays.copyOf(count, len);
                base = Arrays.copyOf(base, len);
            }
            int g = groups - 1;
            // 공용 인덱스(null)를 쓰는 조각은 따로 (그릴 때 크기를 맞춰 가져옴)
            if (g < 0 || vb[g] != v || ib[g] != i || type[g] != t || ubo[g] != u || i == null) {
                if (groups == vb.length) {
                    int len = groups * 2;
                    vb = Arrays.copyOf(vb, len);
                    ib = Arrays.copyOf(ib, len);
                    type = Arrays.copyOf(type, len);
                    ubo = Arrays.copyOf(ubo, len);
                    rangeEnd = Arrays.copyOf(rangeEnd, len);
                }
                g = groups++;
                vb[g] = v;
                ib[g] = i;
                type[g] = t;
                ubo[g] = u;
            }
            first[ranges] = f;
            count[ranges] = c;
            base[ranges] = b;
            ranges++;
            rangeEnd[g] = ranges;
        }

        @Override
        public void accept(GpuBufferSlice[] slices, RenderPass.UniformUploader uploader) {
            this.slices = slices;
            uploader.upload("ChunkSection", slices[ubo[0]]);
        }
    }
}
