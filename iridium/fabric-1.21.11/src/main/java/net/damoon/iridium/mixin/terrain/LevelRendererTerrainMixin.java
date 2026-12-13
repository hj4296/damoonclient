package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.terrain.ArenaSlice;
import net.damoon.iridium.terrain.FaceCulling;
import net.damoon.iridium.terrain.FaceData;
import net.damoon.iridium.terrain.FaceHolder;
import net.damoon.iridium.terrain.RegionRenderer;
import net.damoon.iridium.terrain.OccluderBoxes;
import net.damoon.iridium.terrain.OccluderHolder;
import net.damoon.iridium.terrain.OcclusionCuller;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;

/**
 * 지형 그리기 준비:
 *  - 구역 버퍼에 있는 조각은 바닐라 목록에서 빼고 구역별로 모아 구역마다 그리기 하나로 (RegionRenderer)
 *  - 나머지 조각은 카메라에서 보일 수 있는 면 묶음만 그림 (FaceCulling)
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererTerrainMixin {
    @Inject(method = "prepareChunkRenders", at = @At("HEAD"))
    private void iridium$beginRegions(Matrix4fc modelView, double camX, double camY, double camZ, CallbackInfoReturnable<ChunkSectionsToRender> cir) {
        RegionRenderer.beginFrame();
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        // 관전자 모드(블록 안에 들어갈 수 있음)나 바닐라 가림 계산을 끈 경우에는 가림 컬링도 끔
        boolean on = IridiumConfig.INSTANCE.terrainOcclusionActive() && mc.smartCull && mc.player != null && !mc.player.isSpectator();
        OcclusionCuller.begin(on, mc.getWindow().getWidth(), mc.getWindow().getHeight());
    }

    /** 이번 프레임의 실제 화면 행렬 (화면 흔들림·멀미 효과 포함) */
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void iridium$captureMatrices(com.mojang.blaze3d.resource.GraphicsResourceAllocator allocator, net.minecraft.client.DeltaTracker deltaTracker,
                                         boolean renderBlockOutline, net.minecraft.client.Camera camera, org.joml.Matrix4f modelView,
                                         org.joml.Matrix4f projection, org.joml.Matrix4f cullProjection, GpuBufferSlice fog,
                                         org.joml.Vector4f fogColor, boolean renderSky, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        OcclusionCuller.setMatrices(projection, modelView);
    }

    /** 가림 컬링: 앞에서 그린 가리개에 완전히 가려진 조각은 빈 조각으로 바꿔 건너뜀 */
    @WrapOperation(method = "prepareChunkRenders", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getSectionMesh()Lnet/minecraft/client/renderer/chunk/SectionMesh;"))
    private SectionMesh iridium$occlusion(SectionRenderDispatcher.RenderSection section, Operation<SectionMesh> original,
                                          @Local(argsOnly = true, ordinal = 0) double camX, @Local(argsOnly = true, ordinal = 1) double camY,
                                          @Local(argsOnly = true, ordinal = 2) double camZ) {
        SectionMesh mesh = original.call(section);
        if (!OcclusionCuller.active() || mesh == net.minecraft.client.renderer.chunk.CompiledSectionMesh.UNCOMPILED
                || mesh == net.minecraft.client.renderer.chunk.CompiledSectionMesh.EMPTY) return mesh;
        BlockPos o = section.getRenderOrigin();
        float x = (float) (o.getX() - camX), y = (float) (o.getY() - camY), z = (float) (o.getZ() - camZ);
        // 블록 모델이 칸 밖으로 조금 튀어나올 수 있어 반 블록 넓혀서 검사
        if (OcclusionCuller.occluded(x - 0.5f, y - 0.5f, z - 0.5f, x + 16.5f, y + 16.5f, z + 16.5f)) return net.minecraft.client.renderer.chunk.CompiledSectionMesh.EMPTY;
        int[] boxes = mesh instanceof OccluderHolder holder ? holder.iridium$occluders() : OccluderBoxes.NONE;
        for (int b : boxes) {
            OcclusionCuller.drawBox(x + OccluderBoxes.x0(b), y + OccluderBoxes.y0(b), z + OccluderBoxes.z0(b),
                    x + OccluderBoxes.x1(b), y + OccluderBoxes.y1(b), z + OccluderBoxes.z1(b));
        }
        // 옆·아래 조각이 통째로 꽉 찬 불투명 블록이면(산 속·땅속) 그 조각도 가리개로 (보이는 조각 목록에 없을 때가 많음)
        if (boxes.length != 1 || boxes[0] != OccluderBoxes.FULL) {
            OcclusionCuller.drawSolidNeighbors(section.getSectionNode(), x, y, z);
        }
        return mesh;
    }

    @WrapOperation(method = "prepareChunkRenders", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionMesh;getBuffers(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;)Lnet/minecraft/client/renderer/chunk/SectionBuffers;"))
    private SectionBuffers iridium$collectRegions(SectionMesh mesh, ChunkSectionLayer layer, Operation<SectionBuffers> original,
                                                  @Local SectionRenderDispatcher.RenderSection section,
                                                  @Local(argsOnly = true, ordinal = 0) double camX, @Local(argsOnly = true, ordinal = 1) double camY,
                                                  @Local(argsOnly = true, ordinal = 2) double camZ) {
        SectionBuffers buffers = original.call(mesh, layer);
        if (buffers != null && buffers.getVertexBuffer() instanceof ArenaSlice slice) {
            BlockPos o = section.getRenderOrigin();
            RegionRenderer.collect(layer, buffers, slice, camX - o.getX(), camY - o.getY(), camZ - o.getZ(),
                    section.getVisibility(net.minecraft.util.Util.getMillis()));
            return null; // 바닐라는 이 층을 건너뜀 (조각별 유니폼도 안 만듦)
        }
        if (buffers != null) RegionRenderer.countVanilla(layer, buffers.getIndexCount() / 6);
        return buffers;
    }

    @ModifyReturnValue(method = "prepareChunkRenders", at = @At("RETURN"))
    private ChunkSectionsToRender iridium$finishRegions(ChunkSectionsToRender value, @Local(argsOnly = true) Matrix4fc modelView) {
        return RegionRenderer.finish(value, modelView);
    }

    @WrapOperation(method = "prepareChunkRenders", at = @At(value = "NEW",
            target = "(ILcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/vertex/VertexFormat$IndexType;IILjava/util/function/BiConsumer;)Lcom/mojang/blaze3d/systems/RenderPass$Draw;"))
    private RenderPass.Draw<GpuBufferSlice[]> iridium$faceCulling(int slot, GpuBuffer vertexBuffer, GpuBuffer indexBuffer, VertexFormat.IndexType indexType,
                                                                  int firstIndex, int indexCount, BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> uniforms,
                                                                  Operation<RenderPass.Draw<GpuBufferSlice[]>> original,
                                                                  @Local SectionBuffers buffers, @Local SectionRenderDispatcher.RenderSection section,
                                                                  @Local(argsOnly = true, ordinal = 0) double camX, @Local(argsOnly = true, ordinal = 1) double camY,
                                                                  @Local(argsOnly = true, ordinal = 2) double camZ) {
        FaceData fd;
        if (!IridiumConfig.INSTANCE.faceCullingActive() || indexBuffer != null || firstIndex != 0
                || (fd = ((FaceHolder) (Object) buffers).iridium$faces()) == null || fd.start[FaceData.GROUPS] * 6 != indexCount) {
            return original.call(slot, vertexBuffer, indexBuffer, indexType, firstIndex, indexCount, uniforms);
        }
        BlockPos origin = section.getRenderOrigin();
        int mask = FaceCulling.visibleMask(fd, camX - origin.getX(), camY - origin.getY(), camZ - origin.getZ());
        mask = FaceCulling.occlusionMask(fd, mask, (float) (origin.getX() - camX), (float) (origin.getY() - camY), (float) (origin.getZ() - camZ));
        int[] first = new int[8], count = new int[8];
        int n = FaceCulling.ranges(fd, mask, first, count);
        if (n == 0) return original.call(slot, vertexBuffer, indexBuffer, indexType, 0, 0, uniforms);
        if (n == 1) return original.call(slot, vertexBuffer, indexBuffer, indexType, first[0], count[0], uniforms);
        return original.call(slot, vertexBuffer, indexBuffer, indexType, first[0], count[0], new FaceCulling.MultiDraw(uniforms, first, count, n));
    }
}
