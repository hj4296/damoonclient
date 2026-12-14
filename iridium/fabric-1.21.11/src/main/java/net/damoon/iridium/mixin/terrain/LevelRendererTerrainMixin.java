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
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
    private it.unimi.dsi.fastutil.objects.ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    /** 이번 프레임 시각 (조각마다 시계를 읽지 않도록 한 번만) */
    @org.spongepowered.asm.mixin.Unique
    private long iridium$frameMillis;

    @Inject(method = "prepareChunkRenders", at = @At("HEAD"), cancellable = true)
    private void iridium$beginRegions(Matrix4fc modelView, double camX, double camY, double camZ, CallbackInfoReturnable<ChunkSectionsToRender> cir) {
        boolean bench = net.damoon.iridium.bench.Bench.active();
        if (bench) net.damoon.iridium.bench.Bench.timeStart(net.damoon.iridium.bench.Bench.T_PREP);
        RegionRenderer.beginFrame();
        iridium$frameMillis = net.minecraft.util.Util.getMillis();
        if (!IridiumConfig.INSTANCE.enabled) return; // 전체를 끈 비교용: 바닐라 순서 그대로 (아래 감싸기만 지나감)
        // 바닐라 반복을 통째로 대신함 (결과·순서는 같고, 조각마다 하던 일만 줄임)
        net.minecraft.client.renderer.texture.AbstractTexture atlas = net.minecraft.client.Minecraft.getInstance().getTextureManager()
                .getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
        // 구역 그리기까지 한 번에 만들고, 조건이 같으면 지난 프레임 목록을 다시 씀
        ChunkSectionsToRender list = net.damoon.iridium.terrain.ChunkListBuilder.build(this.visibleSections, modelView, camX, camY, camZ,
                iridium$frameMillis, atlas.getTextureView());
        if (bench) net.damoon.iridium.bench.Bench.timeEnd(net.damoon.iridium.bench.Bench.T_PREP);
        cir.setReturnValue(list);
    }

    /** 보이는 조각 목록이 새로 만들어짐 (비운 뒤 다시 채움) → 지난 그릴 목록을 다시 쓰지 않음 */
    @Inject(method = "clearVisibleSections", at = @At("HEAD"))
    private void iridium$visibleChanged(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        net.damoon.iridium.terrain.ChunkListBuilder.visGen++;
    }

    /** 바닐라는 조각마다 시계(glfwGetTime)를 읽음 → 프레임 시작에 한 번 읽은 값을 씀 (1ms 안 차이라 나타나기 효과도 같음) */
    @org.spongepowered.asm.mixin.injection.Redirect(method = "prepareChunkRenders", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getMillis()J"))
    private long iridium$frameMillis() {
        return iridium$frameMillis;
    }

    /** 엔티티를 고르기 전에 이번 프레임 가림 계산 (지형 조각·엔티티·블록 엔티티가 같은 결과를 씀) */
    @Inject(method = "extractVisibleEntities", at = @At("HEAD"))
    private void iridium$occlusionPass(net.minecraft.client.Camera camera, net.minecraft.client.renderer.culling.Frustum frustum,
                                       net.minecraft.client.DeltaTracker deltaTracker, net.minecraft.client.renderer.state.LevelRenderState state,
                                       org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        // 관전자 모드(블록 안에 들어갈 수 있음)나 바닐라 가림 계산을 끈 경우에는 가림 컬링도 끔
        boolean on = IridiumConfig.INSTANCE.terrainOcclusionActive() && mc.smartCull && mc.player != null && !mc.player.isSpectator();
        // 이 컴퓨터에서 가림 컬링이 실제로 빠른지 자동으로 재서 고름
        on = net.damoon.iridium.terrain.OcclusionGovernor.frame(on);
        net.minecraft.world.phys.Vec3 cam = camera.position();
        net.damoon.iridium.terrain.DepthCulling.newFrame();
        OcclusionCuller.runPass(this.visibleSections, on, mc.getWindow().getWidth(), mc.getWindow().getHeight(), cam.x, cam.y, cam.z);
    }

    /** 지형에 완전히 가려진 몹·아이템 등은 렌더 상태를 만들지 않음 */
    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean iridium$entityOcclusion(net.minecraft.client.renderer.entity.EntityRenderDispatcher dispatcher, net.minecraft.world.entity.Entity entity,
                                            net.minecraft.client.renderer.culling.Frustum frustum, double camX, double camY, double camZ, Operation<Boolean> original) {
        return original.call(dispatcher, entity, frustum, camX, camY, camZ)
                && !net.damoon.iridium.terrain.DepthCulling.entityHidden(dispatcher, entity, camX, camY, camZ);
    }

    /** 지형에 완전히 가려진 블록 엔티티(상자·표지판 등)는 건너뜀 (멀리서도 보이게 만든 신호기 등 전역 목록은 그대로) */
    @WrapOperation(method = "extractVisibleBlockEntities", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"))
    private net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState iridium$blockEntityOcclusion(
            net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher dispatcher, net.minecraft.world.level.block.entity.BlockEntity be,
            float partialTick, net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay crumbling,
            Operation<net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState> original, @Local(argsOnly = true) net.minecraft.client.Camera camera) {
        net.minecraft.world.phys.Vec3 cam = camera.position();
        if (net.damoon.iridium.terrain.DepthCulling.blockEntityHidden(be, cam.x, cam.y, cam.z)) return null;
        return original.call(dispatcher, be, partialTick, crumbling);
    }

    /** 이번 프레임의 실제 화면 행렬 (화면 흔들림·멀미 효과 포함) */
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void iridium$captureMatrices(com.mojang.blaze3d.resource.GraphicsResourceAllocator allocator, net.minecraft.client.DeltaTracker deltaTracker,
                                         boolean renderBlockOutline, net.minecraft.client.Camera camera, org.joml.Matrix4f modelView,
                                         org.joml.Matrix4f projection, org.joml.Matrix4f cullProjection, GpuBufferSlice fog,
                                         org.joml.Vector4f fogColor, boolean renderSky, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        OcclusionCuller.setMatrices(projection, modelView);
    }

    /** 가림 컬링: 이번 프레임 가림 계산에서 완전히 가려진 조각은 빈 조각으로 바꿔 건너뜀 */
    @WrapOperation(method = "prepareChunkRenders", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getSectionMesh()Lnet/minecraft/client/renderer/chunk/SectionMesh;"))
    private SectionMesh iridium$occlusion(SectionRenderDispatcher.RenderSection section, Operation<SectionMesh> original,
                                          @Local(argsOnly = true, ordinal = 0) double camX, @Local(argsOnly = true, ordinal = 1) double camY,
                                          @Local(argsOnly = true, ordinal = 2) double camZ) {
        SectionMesh mesh = original.call(section);
        if (OcclusionCuller.isCulledSection(section.getSectionNode())) return net.minecraft.client.renderer.chunk.CompiledSectionMesh.EMPTY;
        return mesh;
    }

    @WrapOperation(method = "prepareChunkRenders", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionMesh;getBuffers(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;)Lnet/minecraft/client/renderer/chunk/SectionBuffers;"))
    private SectionBuffers iridium$collectRegions(SectionMesh mesh, ChunkSectionLayer layer, Operation<SectionBuffers> original,
                                                  @Local SectionRenderDispatcher.RenderSection section,
                                                  @Local(argsOnly = true, ordinal = 0) double camX, @Local(argsOnly = true, ordinal = 1) double camY,
                                                  @Local(argsOnly = true, ordinal = 2) double camZ) {
        if (!net.damoon.iridium.bench.Bench.active()) return iridium$collect(mesh, layer, original, section, camX, camY, camZ);
        long t = System.nanoTime();
        SectionBuffers r = iridium$collect(mesh, layer, original, section, camX, camY, camZ);
        net.damoon.iridium.bench.Bench.timeAdd(net.damoon.iridium.bench.Bench.T_COLLECT, System.nanoTime() - t);
        return r;
    }

    @org.spongepowered.asm.mixin.Unique
    private SectionBuffers iridium$collect(SectionMesh mesh, ChunkSectionLayer layer, Operation<SectionBuffers> original,
                                           SectionRenderDispatcher.RenderSection section, double camX, double camY, double camZ) {
        SectionBuffers buffers = original.call(mesh, layer);
        if (buffers != null && net.damoon.iridium.render.ShaderPatch.skipLayer(layer)) return null;
        if (buffers != null && layer == ChunkSectionLayer.TRANSLUCENT && buffers.getVertexBuffer() instanceof ArenaSlice) {
            // 구역 버퍼에 있는 반투명 조각 (바닐라 목록 끝에 따로 붙임)
            BlockPos o = section.getRenderOrigin();
            RegionRenderer.collectTranslucent(buffers, o.getX(), o.getY(), o.getZ(), section.getVisibility(iridium$frameMillis));
            return null;
        }
        if (buffers != null && buffers.getVertexBuffer() instanceof ArenaSlice slice) {
            BlockPos o = section.getRenderOrigin();
            RegionRenderer.collect(layer, buffers, slice, camX - o.getX(), camY - o.getY(), camZ - o.getZ(),
                    section.getVisibility(iridium$frameMillis));
            return null; // 바닐라는 이 층을 건너뜀 (조각별 유니폼도 안 만듦)
        }
        if (buffers != null) OccluderBoxes.DEBUG_QUADS = buffers.getIndexCount() / 6;
        if (buffers != null && OcclusionCuller.active() && mesh instanceof net.damoon.iridium.terrain.OccluderHolder holder
                && OccluderBoxes.layerHidden(holder.iridium$layerBounds(), layer, section.getRenderOrigin(), camX, camY, camZ)) {
            RegionRenderer.countHiddenLayer(layer, buffers.getIndexCount() / 6);
            return null; // 반투명·실 층 전체가 가려짐
        }
        if (buffers != null) RegionRenderer.countVanilla(layer, buffers.getIndexCount() / 6);
        return buffers;
    }

    @ModifyReturnValue(method = "prepareChunkRenders", at = @At("RETURN"))
    private ChunkSectionsToRender iridium$finishRegions(ChunkSectionsToRender value, @Local(argsOnly = true) Matrix4fc modelView) {
        if (!net.damoon.iridium.bench.Bench.active()) return RegionRenderer.finish(value, modelView);
        long t = System.nanoTime();
        ChunkSectionsToRender r = RegionRenderer.finish(value, modelView);
        net.damoon.iridium.bench.Bench.timeAdd(net.damoon.iridium.bench.Bench.T_FINISH, System.nanoTime() - t);
        net.damoon.iridium.bench.Bench.timeEnd(net.damoon.iridium.bench.Bench.T_PREP);
        return r;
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
