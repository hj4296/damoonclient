package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.opengl.GlBuffer;
import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.Uniform;
import com.mojang.blaze3d.opengl.GlConst;
import com.mojang.blaze3d.opengl.GlRenderPass;
import com.mojang.blaze3d.opengl.GlRenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.damoon.iridium.terrain.FaceCulling;
import net.damoon.iridium.terrain.RegionRenderer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.IntBuffer;

/**
 * 지형 그리기 여러 개를 GL 명령 한 번으로:
 *  - 층 그리기(LayerDraw): 층 하나의 모든 구역을 직접, 구역마다 glMultiDrawElementsBaseVertex 한 번으로
 *  - 반투명 그리기(TranslucentDraw): 먼 것부터, 같은 구역 버퍼·유니폼이 이어지는 조각들을 한 번에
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

    @Shadow @Final private GlDevice device;

    /**
     * 층 하나의 모든 구역을 직접 그림: 인덱스 버퍼는 한 번만 연결하고, 구역마다 정점 버퍼·유니폼(구역 원점)만 바꿔 끼운 뒤
     * 그 구역의 모든 범위를 glMultiDrawElementsBaseVertex 한 번으로. (바닐라는 그리기마다 연결·유니폼 찾기·그리기를 따로 함)
     * 첫 구역의 유니폼은 바닐라가 그리기 직전에 이미 올림 (LayerDraw.accept).
     */
    @Unique
    private void iridium$drawLayer(GlRenderPass pass, RegionRenderer.LayerDraw ld, VertexFormat.IndexType indexType, GlRenderPipeline pipeline) {
        VertexFormat format = pipeline.info().getVertexFormat();
        int mode = GlConst.toGl(pipeline.info().getVertexFormatMode()), type = GlConst.toGl(indexType);
        long bytes = indexType.bytes;
        int binding = pipeline.program().getUniform("ChunkSection") instanceof Uniform.Ubo(int b) ? b : -1;
        int indexHandle = ((GlBufferAccessor) ((GlRenderPassAccessor) pass).iridium$indexBuffer()).iridium$handle();
        boolean probe = net.damoon.iridium.bench.OcclusionProbe.active;
        int start = 0;
        for (int r = 0; r < ld.regions; r++) {
            int end = ld.rangeEnd[r];
            this.device.vertexArrayCache().bindVertexArray(format, (GlBuffer) ld.buffers[r]);
            if (r == 0) GlStateManager._glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, indexHandle);
            else if (binding >= 0) {
                GpuBufferSlice u = ld.slices[ld.ubo[r]];
                GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, binding, ((GlBufferAccessor) u.buffer()).iridium$handle(), u.offset(), u.length());
            }
            int n = end - start;
            if (probe) {
                // 진단(벤치마크): 범위마다 가림 질의를 붙여 따로 그림
                for (int i = start; i < end; i++) {
                    net.damoon.iridium.bench.OcclusionProbe.draw(mode, ld.count[i], type, (long) ld.first[i] * bytes, ld.base[i], ld.layer);
                }
            } else if (n == 1) {
                GL32C.glDrawElementsBaseVertex(mode, ld.count[start], type, (long) ld.first[start] * bytes, ld.base[start]);
            } else if (n > 1) {
                iridium$ensure(n);
                IntBuffer counts = iridium$counts, bases = iridium$bases;
                PointerBuffer offsets = iridium$offsets;
                for (int i = 0; i < n; i++) {
                    counts.put(i, ld.count[start + i]);
                    bases.put(i, ld.base[start + i]);
                    offsets.put(i, ld.first[start + i] * bytes);
                }
                counts.limit(n);
                bases.limit(n);
                offsets.limit(n);
                GL32C.glMultiDrawElementsBaseVertex(mode, counts, type, offsets, bases);
                counts.clear();
                bases.clear();
                offsets.clear();
            }
            start = end;
        }
    }

    /**
     * 반투명 조각 전부를 직접 그림 (먼 것부터). 묶음마다 바뀐 것(정점 버퍼·인덱스 버퍼·유니폼)만 다시 연결하고 한 번에 그림.
     * 첫 묶음의 유니폼은 바닐라가 그리기 직전에 이미 올림 (TranslucentDraw.accept).
     */
    @Unique
    private void iridium$drawTranslucent(RegionRenderer.TranslucentDraw td, GlRenderPipeline pipeline) {
        VertexFormat format = pipeline.info().getVertexFormat();
        int mode = GlConst.toGl(pipeline.info().getVertexFormatMode());
        int binding = pipeline.program().getUniform("ChunkSection") instanceof Uniform.Ubo(int b) ? b : -1;
        com.mojang.blaze3d.buffers.GpuBuffer lastIb = null;
        int lastUbo = td.ubo[0], start = 0;
        for (int g = 0; g < td.groups; g++) {
            int end = td.rangeEnd[g];
            this.device.vertexArrayCache().bindVertexArray(format, (GlBuffer) td.vb[g]);
            com.mojang.blaze3d.buffers.GpuBuffer ib = td.ib[g];
            VertexFormat.IndexType indexType = td.type[g];
            if (ib == null) {
                // 공용 사각형 인덱스 (구역 버퍼에 없는 조각, 거의 없음)
                RenderSystem.AutoStorageIndexBuffer seq = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
                ib = seq.getBuffer(td.count[start]);
                indexType = seq.type();
            }
            if (g == 0 || ib != lastIb) {
                GlStateManager._glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, ((GlBufferAccessor) ib).iridium$handle());
                lastIb = ib;
            }
            if (td.ubo[g] != lastUbo && binding >= 0) {
                GpuBufferSlice u = td.slices[td.ubo[g]];
                GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, binding, ((GlBufferAccessor) u.buffer()).iridium$handle(), u.offset(), u.length());
                lastUbo = td.ubo[g];
            }
            int type = GlConst.toGl(indexType), n = end - start;
            long bytes = indexType.bytes;
            if (n == 1) {
                GL32C.glDrawElementsBaseVertex(mode, td.count[start], type, (long) td.first[start] * bytes, td.base[start]);
            } else if (n > 1) {
                iridium$ensure(n);
                IntBuffer counts = iridium$counts, bases = iridium$bases;
                PointerBuffer offsets = iridium$offsets;
                for (int i = 0; i < n; i++) {
                    counts.put(i, td.count[start + i]);
                    bases.put(i, td.base[start + i]);
                    offsets.put(i, td.first[start + i] * bytes);
                }
                counts.limit(n);
                bases.limit(n);
                offsets.limit(n);
                GL32C.glMultiDrawElementsBaseVertex(mode, counts, type, offsets, bases);
                counts.clear();
                bases.clear();
                offsets.clear();
            }
            start = end;
        }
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
        if (consumer instanceof RegionRenderer.LayerDraw ld) {
            iridium$drawLayer(pass, ld, indexType, pipeline);
            return;
        }
        if (consumer instanceof RegionRenderer.TranslucentDraw td) {
            iridium$drawTranslucent(td, pipeline);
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
