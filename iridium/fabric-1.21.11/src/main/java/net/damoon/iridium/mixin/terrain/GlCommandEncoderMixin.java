package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.opengl.GlConst;
import com.mojang.blaze3d.opengl.GlRenderPass;
import com.mojang.blaze3d.opengl.GlRenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.damoon.iridium.terrain.FaceCulling;
import net.damoon.iridium.terrain.RegionRenderer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.IntBuffer;

/**
 * 지형 그리기 여러 개를 GL 명령 한 번으로:
 *  - 구역 그리기(RegionDraw): 구역 안 조각들을 glMultiDrawElementsBaseVertex 한 번으로
 *  - 면 거르기로 범위가 여러 개가 된 조각(MultiDraw): glMultiDrawElements 한 번으로
 */
@Mixin(GlCommandEncoder.class)
public abstract class GlCommandEncoderMixin {
    @Unique private static IntBuffer iridium$counts = MemoryUtil.memAllocInt(1024);
    @Unique private static IntBuffer iridium$bases = MemoryUtil.memAllocInt(1024);
    @Unique private static PointerBuffer iridium$offsets = MemoryUtil.memAllocPointer(1024);

    @Unique
    private static void iridium$ensure(int n) {
        if (iridium$counts.capacity() >= n) return;
        int cap = Math.max(n, iridium$counts.capacity() * 2);
        MemoryUtil.memFree(iridium$counts);
        MemoryUtil.memFree(iridium$bases);
        MemoryUtil.memFree(iridium$offsets);
        iridium$counts = MemoryUtil.memAllocInt(cap);
        iridium$bases = MemoryUtil.memAllocInt(cap);
        iridium$offsets = MemoryUtil.memAllocPointer(cap);
    }

    @WrapOperation(method = "executeDrawMultiple", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/opengl/GlCommandEncoder;drawFromBuffers(Lcom/mojang/blaze3d/opengl/GlRenderPass;IIILcom/mojang/blaze3d/vertex/VertexFormat$IndexType;Lcom/mojang/blaze3d/opengl/GlRenderPipeline;I)V"))
    private void iridium$multiDraw(GlCommandEncoder self, GlRenderPass pass, int baseVertex, int firstIndex, int indexCount,
                                   VertexFormat.IndexType indexType, GlRenderPipeline pipeline, int instances, Operation<Void> original,
                                   @Local RenderPass.Draw<?> draw) {
        Object consumer = draw.uniformUploaderConsumer();
        if (indexType == null || instances != 1 || baseVertex != 0) {
            original.call(self, pass, baseVertex, firstIndex, indexCount, indexType, pipeline, instances);
            return;
        }
        if (consumer instanceof RegionRenderer.RegionDraw rd) {
            if (rd.n == 0) return;
            if (net.damoon.iridium.bench.OcclusionProbe.active) {
                // 진단(벤치마크): 연결만 원래 경로로 하고, 범위마다 가림 질의를 붙여 따로 그림
                original.call(self, pass, rd.base[0], rd.first[0], 0, indexType, pipeline, 1);
                int mode = GlConst.toGl(pipeline.info().getVertexFormatMode()), type = GlConst.toGl(indexType);
                for (int i = 0; i < rd.n; i++) {
                    net.damoon.iridium.bench.OcclusionProbe.draw(mode, rd.count[i], type, (long) rd.first[i] * indexType.bytes, rd.base[i], rd.layer);
                }
                return;
            }
            // 첫 범위는 원래 경로로 (정점 배열·인덱스 버퍼 연결까지 그대로), 나머지는 같은 연결 상태에서 한 번에
            original.call(self, pass, rd.base[0], rd.first[0], rd.count[0], indexType, pipeline, 1);
            int rest = rd.n - 1;
            if (rest == 0) return;
            iridium$ensure(rest);
            IntBuffer counts = iridium$counts, bases = iridium$bases;
            PointerBuffer offsets = iridium$offsets;
            long bytes = indexType.bytes;
            for (int i = 0; i < rest; i++) {
                counts.put(i, rd.count[i + 1]);
                bases.put(i, rd.base[i + 1]);
                offsets.put(i, rd.first[i + 1] * bytes);
            }
            counts.limit(rest);
            bases.limit(rest);
            offsets.limit(rest);
            GL32C.glMultiDrawElementsBaseVertex(GlConst.toGl(pipeline.info().getVertexFormatMode()), counts, GlConst.toGl(indexType), offsets, bases);
            counts.clear();
            bases.clear();
            offsets.clear();
            return;
        }
        if (consumer instanceof FaceCulling.MultiDraw md) {
            original.call(self, pass, 0, md.first[0], md.count[0], indexType, pipeline, 1);
            int rest = md.n - 1;
            iridium$ensure(rest);
            IntBuffer counts = iridium$counts;
            PointerBuffer offsets = iridium$offsets;
            for (int i = 0; i < rest; i++) {
                counts.put(i, md.count[i + 1]);
                offsets.put(i, (long) md.first[i + 1] * indexType.bytes);
            }
            counts.limit(rest);
            offsets.limit(rest);
            GL14C.glMultiDrawElements(GlConst.toGl(pipeline.info().getVertexFormatMode()), counts, GlConst.toGl(indexType), offsets);
            counts.clear();
            offsets.clear();
            return;
        }
        original.call(self, pass, baseVertex, firstIndex, indexCount, indexType, pipeline, instances);
    }
}
