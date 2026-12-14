package net.damoon.iridium.mixin;

import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.damoon.iridium.render.OutlineTracker;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

/** 엔티티 윤곽선 타겟을 바꾸는 모든 길을 지켜봄 ({@link OutlineTracker}) */
@Mixin(GlCommandEncoder.class)
public abstract class OutlineWriteMixin {
    @Inject(method = "createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalInt;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;", at = @At("HEAD"))
    private void iridium$pass(Supplier<String> label, GpuTextureView color, OptionalInt clear, @Nullable GpuTextureView depth, OptionalDouble clearDepth, CallbackInfoReturnable<RenderPass> cir) {
        OutlineTracker.written(color.texture());
    }

    @Inject(method = "clearColorTexture", at = @At("HEAD"))
    private void iridium$clear(GpuTexture texture, int argb, CallbackInfo ci) {
        OutlineTracker.cleared(texture, argb);
    }

    @Inject(method = "clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;D)V", at = @At("HEAD"))
    private void iridium$clearBoth(GpuTexture texture, int argb, GpuTexture depth, double clearDepth, CallbackInfo ci) {
        OutlineTracker.cleared(texture, argb);
    }

    /** 일부 영역만 지우면 나머지가 남으므로 그린 것으로 침 */
    @Inject(method = "clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;ILcom/mojang/blaze3d/textures/GpuTexture;DIIII)V", at = @At("HEAD"))
    private void iridium$clearRegion(GpuTexture texture, int argb, GpuTexture depth, double clearDepth, int x, int y, int w, int h, CallbackInfo ci) {
        OutlineTracker.written(texture);
    }

    @Inject(method = "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIII)V", at = @At("HEAD"))
    private void iridium$writeImage(GpuTexture texture, NativeImage image, int a, int b, int c, int d, int e, int f, int g, int h, CallbackInfo ci) {
        OutlineTracker.written(texture);
    }

    @Inject(method = "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/nio/ByteBuffer;Lcom/mojang/blaze3d/platform/NativeImage$Format;IIIIII)V", at = @At("HEAD"))
    private void iridium$writeBytes(GpuTexture texture, ByteBuffer data, NativeImage.Format format, int a, int b, int c, int d, int e, int f, CallbackInfo ci) {
        OutlineTracker.written(texture);
    }

    @Inject(method = "copyTextureToTexture", at = @At("HEAD"))
    private void iridium$copy(GpuTexture from, GpuTexture to, int a, int b, int c, int d, int e, int f, int g, CallbackInfo ci) {
        OutlineTracker.written(to);
    }
}
