package net.damoon.iridium.mixin.terrain;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 렌더 패스에 연결된 인덱스 버퍼 (지형을 직접 그릴 때 씀) */
@Mixin(GlRenderPass.class)
public interface GlRenderPassAccessor {
    @Accessor("indexBuffer")
    GpuBuffer iridium$indexBuffer();
}
