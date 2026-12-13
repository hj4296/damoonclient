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
 */
public final class ChunkListBuilder {
    private ChunkListBuilder() {}

    private static final ChunkSectionLayer[] LAYERS = ChunkSectionLayer.values();
    private static final DynamicUniforms.ChunkSectionInfo[] NO_INFOS = new DynamicUniforms.ChunkSectionInfo[0];
    private static final int[] TMP_FIRST = new int[8], TMP_COUNT = new int[8];

    public static ChunkSectionsToRender build(List<SectionRenderDispatcher.RenderSection> visible, Matrix4fc modelView,
                                              double camX, double camY, double camZ, long millis, GpuTextureView atlas) {
        EnumMap<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> perLayer = new EnumMap<>(ChunkSectionLayer.class);
        for (ChunkSectionLayer layer : LAYERS) perLayer.put(layer, new ArrayList<>());
        List<DynamicUniforms.ChunkSectionInfo> infos = new ArrayList<>();
        int texW = atlas.getWidth(0), texH = atlas.getHeight(0);
        // 바닐라는 조각마다 같은 행렬을 복사함 → 한 번만 복사해서 같이 씀 (유니폼에 쓰는 값은 같음)
        Matrix4f mv = new Matrix4f(modelView);
        int maxIndices = 0;
        boolean occlusion = OcclusionCuller.active();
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
                if (buffers.getVertexBuffer() instanceof ArenaSlice slice) {
                    RegionRenderer.collect(layer, buffers, slice, rx, ry, rz, section.getVisibility(millis));
                    continue;
                }
                int indexCount = buffers.getIndexCount();
                if (occlusion && mesh instanceof OccluderHolder holder
                        && OccluderBoxes.layerHidden(holder.iridium$layerBounds(), layer, origin, camX, camY, camZ)) {
                    RegionRenderer.countHiddenLayer(layer, indexCount / 6);
                    continue; // 반투명·실 층 전체가 가려짐
                }
                RegionRenderer.countVanilla(layer, indexCount / 6);
                if (infoIndex == -1) {
                    infoIndex = infos.size();
                    infos.add(new DynamicUniforms.ChunkSectionInfo(mv, ox, oy, oz, section.getVisibility(millis), texW, texH));
                }
                GpuBuffer indexBuffer;
                VertexFormat.IndexType indexType;
                if (buffers.getIndexBuffer() == null) {
                    if (indexCount > maxIndices) maxIndices = indexCount;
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
        GpuBufferSlice[] slices = RenderSystem.getDynamicUniforms().writeChunkSections(infos.toArray(NO_INFOS));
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
