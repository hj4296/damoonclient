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

/**
 * 지형 조각을 다 만든 뒤(청크 빌드 스레드), 불투명·컷아웃 층의
 * 1) 면을 방향별로 늘어놓고 (FaceSorter)
 * 2) 정점 위치를 구역 원점 기준으로 바꿈 (RegionRenderer.bake)
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
    @Inject(method = "compile", at = @At("RETURN"))
    private void iridium$sortFaces(SectionPos sectionPos, RenderSectionRegion region, VertexSorting sorting, SectionBufferBuilderPack pack,
                                   CallbackInfoReturnable<SectionCompiler.Results> cir) {
        SectionCompiler.Results results = cir.getReturnValue();
        boolean bake = IridiumConfig.INSTANCE.regionRenderingActive();
        prepare(results.renderedLayers.get(ChunkSectionLayer.SOLID), sectionPos, bake);
        prepare(results.renderedLayers.get(ChunkSectionLayer.CUTOUT), sectionPos, bake);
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
