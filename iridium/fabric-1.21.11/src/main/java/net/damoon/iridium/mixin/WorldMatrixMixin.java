package net.damoon.iridium.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.damoon.iridium.render.ModelFaceCull;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 월드를 그리는 동안만, 실제 화면 행렬(화면 흔들림·멀미 포함)로 몹 모델 뒷면 판단을 켬 */
@Mixin(LevelRenderer.class)
public abstract class WorldMatrixMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void iridium$beginWorld(com.mojang.blaze3d.resource.GraphicsResourceAllocator allocator, DeltaTracker deltaTracker,
                                    boolean renderBlockOutline, Camera camera, Matrix4f modelView, Matrix4f projection, Matrix4f cullProjection,
                                    GpuBufferSlice fog, Vector4f fogColor, boolean renderSky, CallbackInfo ci) {
        ModelFaceCull.beginWorld(projection, modelView);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void iridium$endWorld(CallbackInfo ci) {
        ModelFaceCull.endWorld();
    }
}
