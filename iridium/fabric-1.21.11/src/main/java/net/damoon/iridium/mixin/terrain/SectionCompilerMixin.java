package net.damoon.iridium.mixin.terrain;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.terrain.FaceData;
import net.damoon.iridium.terrain.FaceHolder;
import net.damoon.iridium.terrain.FaceSorter;
import net.damoon.iridium.terrain.RegionRenderer;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.damoon.iridium.terrain.OccluderBoxes;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;

/**
 * 지형 조각을 다 만든 뒤(청크 빌드 스레드), 불투명·컷아웃 층의
 * 1) 면을 방향별로 늘어놓고 (FaceSorter)
 * 2) 정점 위치를 구역 원점 기준으로 바꿈 (RegionRenderer.bake)
 * 3) 꽉 찬 불투명 덩어리를 가리개 상자로 정리 (OccluderBoxes, 가림 컬링용)
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
    /** 빌드 스레드마다 지금 만드는 조각의 가리개 (resolve 직전에 계산 → compile 끝에서 결과에 붙임) */
    private static final ThreadLocal<int[]> IRIDIUM$OCCLUDERS = new ThreadLocal<>();

    @WrapOperation(method = "compile", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/VisGraph;resolve()Lnet/minecraft/client/renderer/chunk/VisibilitySet;"))
    private VisibilitySet iridium$occluders(VisGraph graph, Operation<VisibilitySet> original) {
        // resolve() 는 빈칸 채우기를 하면서 같은 비트 집합을 덮어쓰므로 그 전에 읽음
        IRIDIUM$OCCLUDERS.set(IridiumConfig.INSTANCE.terrainOcclusionActive()
                ? OccluderBoxes.compute(((VisGraphAccessor) graph).iridium$bitSet().toLongArray()) : OccluderBoxes.NONE);
        return original.call(graph);
    }

    @Inject(method = "compile", at = @At("RETURN"))
    private void iridium$sortFaces(SectionPos sectionPos, RenderSectionRegion region, VertexSorting sorting, SectionBufferBuilderPack pack,
                                   CallbackInfoReturnable<SectionCompiler.Results> cir) {
        SectionCompiler.Results results = cir.getReturnValue();
        int[] occ = IRIDIUM$OCCLUDERS.get();
        IRIDIUM$OCCLUDERS.remove();
        ((net.damoon.iridium.terrain.OccluderHolder) (Object) results).iridium$setOccluders(occ == null ? OccluderBoxes.NONE : occ);
        ((net.damoon.iridium.terrain.OccluderHolder) (Object) results).iridium$setLayerBounds(
                OccluderBoxes.layerBounds(results.renderedLayers.get(ChunkSectionLayer.TRANSLUCENT), results.renderedLayers.get(ChunkSectionLayer.TRIPWIRE)));
        boolean bake = IridiumConfig.INSTANCE.regionRenderingActive();
        prepare(results.renderedLayers.get(ChunkSectionLayer.SOLID), sectionPos, bake);
        prepare(results.renderedLayers.get(ChunkSectionLayer.CUTOUT), sectionPos, bake);
        // 반투명: 정렬(사각형 중심)은 이미 조각 기준으로 계산해 둔 뒤라 정점 위치만 구역 기준으로 바꿈
        MeshData translucent = results.renderedLayers.get(ChunkSectionLayer.TRANSLUCENT);
        if (bake && RegionRenderer.TRANSLUCENT_REGIONS && translucent != null && translucent.indexBuffer() != null) {
            MeshData.DrawState st = translucent.drawState();
            if (st.format() == com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK) {
                RegionRenderer.bake(translucent.vertexBuffer(), st.format().getVertexSize(), st.format().getOffset(VertexFormatElement.POSITION), st.vertexCount(), sectionPos);
                FaceData fd = new FaceData();
                fd.baked = true;
                ((FaceHolder) (Object) translucent).iridium$setFaces(fd);
            }
        }
    }

    private static void prepare(MeshData mesh, SectionPos pos, boolean bake) {
        if (mesh == null) return;
        FaceData fd = FaceSorter.sort(mesh);
        if (fd == null) return;
        MeshData.DrawState st = mesh.drawState();
        if (bake && st.format() == com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK) {
            RegionRenderer.bake(mesh.vertexBuffer(), st.format().getVertexSize(), st.format().getOffset(VertexFormatElement.POSITION), st.vertexCount(), pos);
            fd.baked = true;
        }
        ((FaceHolder) (Object) mesh).iridium$setFaces(fd);
    }
}
