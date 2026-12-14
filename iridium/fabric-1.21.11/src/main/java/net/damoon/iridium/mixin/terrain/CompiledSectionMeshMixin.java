package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.vertex.MeshData;
import net.damoon.iridium.terrain.ArenaSlice;
import net.damoon.iridium.terrain.FaceData;
import net.damoon.iridium.terrain.FaceHolder;
import net.damoon.iridium.terrain.RegionRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;
import java.util.function.Supplier;

/**
 * 그래픽 카드에 올릴 때:
 *  - 면 방향 정보를 버퍼 쪽으로 옮겨 둠
 *  - 구역 기준으로 바꿔 둔(bake) 불투명·컷아웃·반투명 층은 조각마다 GL 버퍼를 만들지 않고 구역 버퍼에 자리를 받아 씀
 *    (반투명은 정렬된 인덱스도 구역 인덱스 버퍼에)
 */
@Mixin(CompiledSectionMesh.class)
public abstract class CompiledSectionMeshMixin implements net.damoon.iridium.terrain.OccluderHolder {
    @org.spongepowered.asm.mixin.Unique private int[] iridium$occluders = net.damoon.iridium.terrain.OccluderBoxes.NONE;

    @Override
    public int[] iridium$occluders() {
        return iridium$occluders;
    }

    @Override
    public void iridium$setOccluders(int[] boxes) {
        iridium$occluders = boxes;
    }

    @org.spongepowered.asm.mixin.Unique private float[] iridium$layerBounds;

    @Override
    public float[] iridium$layerBounds() {
        return iridium$layerBounds;
    }

    @Override
    public void iridium$setLayerBounds(float[] bounds) {
        iridium$layerBounds = bounds;
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void iridium$takeOccluders(net.minecraft.client.renderer.chunk.TranslucencyPointOfView pov, net.minecraft.client.renderer.chunk.SectionCompiler.Results results, CallbackInfo ci) {
        net.damoon.iridium.terrain.OccluderHolder r = (net.damoon.iridium.terrain.OccluderHolder) (Object) results;
        iridium$occluders = r.iridium$occluders();
        iridium$layerBounds = r.iridium$layerBounds();
    }

    @Shadow
    public abstract SectionBuffers getBuffers(ChunkSectionLayer layer);

    private static boolean iridium$baked(MeshData mesh) {
        FaceData fd = ((FaceHolder) (Object) mesh).iridium$faces();
        return fd != null && fd.baked;
    }

    /** 이전 버퍼 종류(조각 버퍼/구역 자리)와 새 데이터 종류가 다르면, 바닐라가 새로 만들게 크기 0짜리로 바꿔 둠 */
    @Inject(method = "uploadMeshLayer", at = @At("HEAD"))
    private void iridium$reconcile(ChunkSectionLayer layer, MeshData mesh, long sectionNode, CallbackInfo ci) {
        SectionBuffers buffers = getBuffers(layer);
        if (buffers == null) return;
        boolean want = iridium$baked(mesh) && RegionRenderer.layerIndex(layer) >= 0;
        GpuBuffer old = buffers.getVertexBuffer();
        if ((old instanceof ArenaSlice) != want) {
            old.close();
            buffers.setVertexBuffer(ArenaSlice.EMPTY);
        }
        // 반투명 인덱스도 같은 쪽(구역 버퍼/조각 버퍼)으로: 다르면 버려서 바닐라가 새로 만들게 함
        GpuBuffer oldIndex = buffers.getIndexBuffer();
        if (oldIndex != null && (oldIndex instanceof ArenaSlice) != (want && layer == ChunkSectionLayer.TRANSLUCENT)) {
            oldIndex.close();
            buffers.setIndexBuffer(null);
        }
    }

    @WrapOperation(method = "uploadMeshLayer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/GpuDevice;createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/GpuBuffer;"))
    private GpuBuffer iridium$arenaCreate(GpuDevice device, Supplier<String> label, int usage, ByteBuffer data, Operation<GpuBuffer> original,
                                          @Local(argsOnly = true) ChunkSectionLayer layer, @Local(argsOnly = true) MeshData mesh,
                                          @Local(argsOnly = true) long sectionNode) {
        if ((usage & GpuBuffer.USAGE_VERTEX) != 0 && RegionRenderer.layerIndex(layer) >= 0 && iridium$baked(mesh)) {
            return RegionRenderer.upload(layer, sectionNode, data);
        }
        if ((usage & GpuBuffer.USAGE_INDEX) != 0 && layer == ChunkSectionLayer.TRANSLUCENT && RegionRenderer.layerIndex(layer) >= 0 && iridium$baked(mesh)) {
            return RegionRenderer.uploadIndex(sectionNode, data);
        }
        return original.call(device, label, usage, data);
    }

    /** 반투명 다시 정렬: 정점이 구역 버퍼에 있으면 인덱스도 구역 인덱스 버퍼에 */
    @WrapOperation(method = "uploadLayerIndexBuffer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/GpuDevice;createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/GpuBuffer;"))
    private GpuBuffer iridium$arenaIndexCreate(GpuDevice device, Supplier<String> label, int usage, ByteBuffer data, Operation<GpuBuffer> original,
                                               @Local(argsOnly = true) ChunkSectionLayer layer, @Local(argsOnly = true) long sectionNode) {
        SectionBuffers buffers = getBuffers(layer);
        if (buffers != null && buffers.getVertexBuffer() instanceof ArenaSlice) return RegionRenderer.uploadIndex(sectionNode, data);
        return original.call(device, label, usage, data);
    }

    @WrapOperation(method = "uploadLayerIndexBuffer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V"))
    private void iridium$arenaIndexWrite(CommandEncoder encoder, GpuBufferSlice slice, ByteBuffer data, Operation<Void> original,
                                         @Local(argsOnly = true) ChunkSectionLayer layer, @Local(argsOnly = true) long sectionNode) {
        if (slice.buffer() instanceof ArenaSlice a) {
            if (data.remaining() <= a.size()) {
                RegionRenderer.rewrite(a, data);
            } else {
                // 자리보다 크면 (보통은 없음) 새 자리를 받음
                a.close();
                getBuffers(layer).setIndexBuffer(RegionRenderer.uploadIndex(sectionNode, data));
                net.damoon.iridium.terrain.OcclusionCuller.bumpEpoch();
            }
            return;
        }
        original.call(encoder, slice, data);
    }

    @WrapOperation(method = "uploadMeshLayer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;writeToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V"))
    private void iridium$arenaWrite(CommandEncoder encoder, GpuBufferSlice slice, ByteBuffer data, Operation<Void> original) {
        if (slice.buffer() instanceof ArenaSlice a) {
            RegionRenderer.rewrite(a, data);
            return;
        }
        original.call(encoder, slice, data);
    }

    @Inject(method = "uploadMeshLayer", at = @At("TAIL"))
    private void iridium$keepFaces(ChunkSectionLayer layer, MeshData mesh, long sectionNode, CallbackInfo ci) {
        SectionBuffers buffers = getBuffers(layer);
        if (buffers != null) ((FaceHolder) (Object) buffers).iridium$setFaces(((FaceHolder) (Object) mesh).iridium$faces());
        net.damoon.iridium.terrain.OcclusionCuller.bumpEpoch(); // 버퍼·개수가 바뀜 → 지난 그릴 목록을 다시 쓰지 않음
    }

    @org.spongepowered.asm.mixin.Unique private GpuBuffer iridium$indexBefore;

    @Inject(method = "uploadLayerIndexBuffer", at = @At("HEAD"))
    private void iridium$beforeResort(ChunkSectionLayer layer, com.mojang.blaze3d.vertex.ByteBufferBuilder.Result result, long sectionNode, CallbackInfo ci) {
        SectionBuffers buffers = getBuffers(layer);
        iridium$indexBefore = buffers == null ? null : buffers.getIndexBuffer();
    }

    /** 반투명 층을 다시 정렬해 올림: 인덱스 버퍼가 새로 만들어졌으면 지난 그릴 목록을 다시 쓰지 않음 (같은 자리에 다시 쓴 것은 그대로 씀) */
    @Inject(method = "uploadLayerIndexBuffer", at = @At("TAIL"))
    private void iridium$resorted(ChunkSectionLayer layer, com.mojang.blaze3d.vertex.ByteBufferBuilder.Result result, long sectionNode, CallbackInfo ci) {
        SectionBuffers buffers = getBuffers(layer);
        if (buffers == null || buffers.getIndexBuffer() != iridium$indexBefore) net.damoon.iridium.terrain.OcclusionCuller.bumpEpoch();
        iridium$indexBefore = null;
    }
}
