package net.damoon.iridium.mixin;

import com.mojang.blaze3d.textures.GpuSampler;
import net.damoon.iridium.bench.Bench;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 벤치마크용: 지형 불투명(+컷아웃) / 반투명 그리기에 걸린 시간과 파이프라인 통계 (-Diridium.bench 일 때만) */
@Mixin(ChunkSectionsToRender.class)
public abstract class BenchGroupMixin {
    @Inject(method = "renderGroup", at = @At("HEAD"))
    private void iridium$benchGroupStart(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo ci) {
        Bench.groupStart(group.ordinal());
    }

    @Inject(method = "renderGroup", at = @At("RETURN"))
    private void iridium$benchGroupEnd(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo ci) {
        Bench.groupEnd(group.ordinal());
    }
}
