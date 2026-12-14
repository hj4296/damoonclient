package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.damoon.iridium.IridiumConfig;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * 바닐라 LevelRenderer.prepareChunkRenders 를 대신하는 빠른 그릴 목록 만들기 (렌더 스레드).
 *
 * 바닐라와 결과가 같도록 순서·유니폼을 그대로 따르면서:
 *  - 구역 버퍼에 있는 층은 구역 목록에 넣고 (RegionRenderer)
 *  - 가려진 조각·층, 카메라 반대쪽 면 묶음은 빼고 (OcclusionCuller, FaceCulling)
 *  - 조각마다 시계 읽기·행렬 복사·믹스인 감싸기 없이 한 번에 돕니다.
 *
 * 다시 쓰기: 보이는 조각 목록(바닐라는 카메라가 2도 넘게 돌거나 지형이 바뀔 때만 새로 만듦), 카메라 위치,
 * 메시·구역 버퍼(세대 번호), 가림 계산 결과, 설정이 지난 프레임과 같으면 그릴 목록을 그대로 다시 씁니다.
 * 프레임마다 새로 쓰는 것은 유니폼(시점 행렬·조각 원점)뿐이라 결과가 똑같습니다.
 */
public final class ChunkListBuilder {
    private ChunkListBuilder() {}

    private static final ChunkSectionLayer[] LAYERS = ChunkSectionLayer.values();
    private static final int[] TMP_FIRST = new int[8], TMP_COUNT = new int[8];
    /** 벤치마크 비교용: -Diridium.bench.nolistreuse 이면 매 프레임 새로 만듦 */
    private static final boolean NO_REUSE = System.getProperty("iridium.bench") != null && Boolean.getBoolean("iridium.bench.nolistreuse");

    /** 바닐라가 보이는 조각 목록을 비울 때마다 +1 (LevelRendererTerrainMixin) */
    public static int visGen;
    /** 그릴 목록을 다시 만든 이유별 횟수: 보이는 목록 새로 만듦, 조각 바뀜, 개수, 카메라, 가림 계산 새로 함, 기타 */
    public static final long[] REBUILD_WHY = new long[6];
    /** 통계: 새로 만든 프레임 / 다시 쓴 프레임 */
    public static long builtFrames, reusedFrames;

    // 지난 목록을 만든 조건
    private static boolean valid, keyOcc, keyFace;
    private static int keyVisGen, keyEpoch, keyVisSize;
    private static long keyOccPasses;
    private static double keyX, keyY, keyZ;
    private static GpuTextureView keyAtlas;

    // 지난 목록: 층별 그리기, 유니폼 칸(원점·나타나기 정도), 인덱스 수
    private static EnumMap<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> perLayer;
    private static int maxIndices, nInfo;
    private static int[] infoPos = new int[3 * 1024];
    private static float[] infoVis = new float[1024];
    private static boolean fadingSeen;

    private static int addInfo(int x, int y, int z, float visibility) {
        if (nInfo == infoVis.length) {
            infoVis = Arrays.copyOf(infoVis, nInfo * 2);
            infoPos = Arrays.copyOf(infoPos, nInfo * 6);
        }
        infoPos[nInfo * 3] = x;
        infoPos[nInfo * 3 + 1] = y;
        infoPos[nInfo * 3 + 2] = z;
        infoVis[nInfo] = visibility;
        if (visibility < 1.0f) fadingSeen = true;
        return nInfo++;
    }

    public static ChunkSectionsToRender build(List<SectionRenderDispatcher.RenderSection> visible, Matrix4fc modelView,
                                              double camX, double camY, double camZ, long millis, GpuTextureView atlas) {
        boolean occlusion = OcclusionCuller.active();
        long occPasses = occlusion ? OcclusionCuller.fullPasses : 0;
        boolean face = IridiumConfig.INSTANCE.faceCullingActive();
        int epoch = OcclusionCuller.epoch();
        if (valid && !NO_REUSE && keyVisGen == visGen && keyEpoch == epoch && keyVisSize == visible.size()
                && keyX == camX && keyY == camY && keyZ == camZ && keyOcc == occlusion && keyOccPasses == occPasses
                && keyFace == face && keyAtlas == atlas) {
            reusedFrames++;
            RegionRenderer.reuseStats();
            FaceCulling.reuseStats();
            return emit(modelView, atlas);
        }
        builtFrames++;
        if (valid) {
            // 측정용: 다시 못 쓴 이유 (여럿이면 앞의 것 하나만)
            int why = keyVisGen != visGen ? 0 : keyEpoch != epoch ? 1 : keyVisSize != visible.size() ? 2
                    : (keyX != camX || keyY != camY || keyZ != camZ) ? 3 : keyOccPasses != occPasses ? 4 : 5;
            REBUILD_WHY[why]++;
        }
        perLayer = new EnumMap<>(ChunkSectionLayer.class);
        for (ChunkSectionLayer layer : LAYERS) perLayer.put(layer, new ArrayList<>());
        nInfo = 0;
        fadingSeen = false;
        int maxIdx = 0;
        for (int s = 0, size = visible.size(); s < size; s++) {
            SectionRenderDispatcher.RenderSection section = visible.get(s);
            if (occlusion && OcclusionCuller.isCulledSection(section.getSectionNode())) continue;
            SectionMesh mesh = section.getSectionMesh();
            BlockPos origin = section.getRenderOrigin();
            int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
            double rx = camX - ox, ry = camY - oy, rz = camZ - oz;
            int infoIndex = -1;
            for (ChunkSectionLayer layer : LAYERS) {
                SectionBuffers buffers = mesh.getBuffers(layer);
                if (buffers == null) continue;
                if (net.damoon.iridium.render.ShaderPatch.skipLayer(layer)) continue;
                boolean translucent = layer == ChunkSectionLayer.TRANSLUCENT && RegionRenderer.TRANSLUCENT_REGIONS;
                if (!translucent && buffers.getVertexBuffer() instanceof ArenaSlice slice) {
                    RegionRenderer.collect(layer, buffers, slice, rx, ry, rz, section.getVisibility(millis));
                    continue;
                }
                int indexCount = buffers.getIndexCount();
                if (occlusion && mesh instanceof OccluderHolder holder
                        && OccluderBoxes.layerHidden(holder.iridium$layerBounds(), layer, origin, camX, camY, camZ)) {
                    RegionRenderer.countHiddenLayer(layer, indexCount / 6);
                    continue; // 반투명·실 층 전체가 가려짐
                }
                if (translucent) {
                    // 반투명은 순서를 지켜 모아 두었다가 먼 것부터 묶어 그림 (구역 버퍼에 없는 조각도 같은 순서 안에)
                    RegionRenderer.collectTranslucent(buffers, ox, oy, oz, section.getVisibility(millis));
                    continue;
                }
                RegionRenderer.countVanilla(layer, indexCount / 6);
                if (infoIndex == -1) infoIndex = addInfo(ox, oy, oz, section.getVisibility(millis));
                GpuBuffer indexBuffer;
                VertexFormat.IndexType indexType;
                if (buffers.getIndexBuffer() == null) {
                    if (indexCount > maxIdx) maxIdx = indexCount;
                    indexBuffer = null;
                    indexType = null;
                } else {
                    indexBuffer = buffers.getIndexBuffer();
                    indexType = buffers.getIndexType();
                }
                int n = infoIndex;
                BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> uniforms = (slices, uploader) -> uploader.upload("ChunkSection", slices[n]);
                RenderPass.Draw<GpuBufferSlice[]> draw = faceCulledDraw(buffers, indexBuffer, indexType, indexCount, uniforms, rx, ry, rz);
                if (draw != null) perLayer.get(layer).add(draw);
            }
        }
        long t = net.damoon.iridium.bench.Bench.active() ? System.nanoTime() : 0;
        maxIdx = Math.max(maxIdx, RegionRenderer.finishInto(perLayer, ChunkListBuilder::addInfo));
        if (t != 0) net.damoon.iridium.bench.Bench.timeAdd(net.damoon.iridium.bench.Bench.T_FINISH, System.nanoTime() - t);
        maxIndices = maxIdx;
        // 나타나는 중인 조각이 있으면 투명도가 프레임마다 바뀌므로 다시 쓰지 않음
        valid = !fadingSeen && !RegionRenderer.anyFading();
        keyVisGen = visGen;
        keyEpoch = epoch;
        keyVisSize = visible.size();
        keyX = camX;
        keyY = camY;
        keyZ = camZ;
        keyOcc = occlusion;
        keyOccPasses = occPasses;
        keyFace = face;
        keyAtlas = atlas;
        return emit(modelView, atlas);
    }

    /** 이번 프레임의 유니폼(시점 행렬·원점)을 써서 그릴 목록을 내줌 */
    private static ChunkSectionsToRender emit(Matrix4fc modelView, GpuTextureView atlas) {
        int texW = atlas.getWidth(0), texH = atlas.getHeight(0);
        // 바닐라는 조각마다 같은 행렬을 복사함 → 한 번만 복사해서 같이 씀 (유니폼에 쓰는 값은 같음)
        Matrix4f mv = new Matrix4f(modelView);
        DynamicUniforms.ChunkSectionInfo[] infos = new DynamicUniforms.ChunkSectionInfo[nInfo];
        for (int i = 0; i < nInfo; i++) {
            infos[i] = new DynamicUniforms.ChunkSectionInfo(mv, infoPos[i * 3], infoPos[i * 3 + 1], infoPos[i * 3 + 2], infoVis[i], texW, texH);
        }
        GpuBufferSlice[] slices = RenderSystem.getDynamicUniforms().writeChunkSections(infos);
        return new ChunkSectionsToRender(atlas, perLayer, maxIndices, slices);
    }

    /** 면 방향 묶음이 있는 조각은 카메라에서 보일 수 있는 묶음만 그림 (없으면 바닐라 그대로). null = 그릴 것 없음 */
    private static RenderPass.Draw<GpuBufferSlice[]> faceCulledDraw(SectionBuffers buffers, GpuBuffer indexBuffer, VertexFormat.IndexType indexType,
                                                                   int indexCount, BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> uniforms,
                                                                   double rx, double ry, double rz) {
        GpuBuffer vertexBuffer = buffers.getVertexBuffer();
        FaceData fd;
        if (!IridiumConfig.INSTANCE.faceCullingActive() || indexBuffer != null
                || (fd = ((FaceHolder) (Object) buffers).iridium$faces()) == null || fd.start[FaceData.GROUPS] * 6 != indexCount) {
            return new RenderPass.Draw<>(0, vertexBuffer, indexBuffer, indexType, 0, indexCount, uniforms);
        }
        int mask = FaceCulling.visibleMask(fd, rx, ry, rz);
        mask = FaceCulling.occlusionMask(fd, mask, (float) -rx, (float) -ry, (float) -rz);
        int n = FaceCulling.ranges(fd, mask, TMP_FIRST, TMP_COUNT);
        if (n == 0) return null;
        if (n == 1) return new RenderPass.Draw<>(0, vertexBuffer, null, null, TMP_FIRST[0], TMP_COUNT[0], uniforms);
        int[] first = java.util.Arrays.copyOf(TMP_FIRST, n), count = java.util.Arrays.copyOf(TMP_COUNT, n);
        return new RenderPass.Draw<>(0, vertexBuffer, null, null, first[0], count[0], new FaceCulling.MultiDraw(uniforms, first, count, n));
    }
}
