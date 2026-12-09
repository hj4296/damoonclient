package net.damoon.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 렌더 해상도 자동 조절: 월드를 그리는 동안 게임의 화면 버퍼를 잠깐 바꿔 끼움 */
@Mixin(Minecraft.class)
public interface MinecraftFramebufferAccessor {
//#if MC >= 1.12
    @Accessor("framebuffer")
//#else
    @Accessor("framebufferMc")
//#endif
    void damoon$setFramebuffer(Framebuffer fb);
}
