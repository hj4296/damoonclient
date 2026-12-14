package net.damoon.iridium.mixin.terrain;

import com.mojang.blaze3d.opengl.GlBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** GL 버퍼 번호 (지형을 직접 그릴 때 유니폼 버퍼를 연결하는 데 씀) */
@Mixin(GlBuffer.class)
public interface GlBufferAccessor {
    @Accessor("handle")
    int iridium$handle();
}
