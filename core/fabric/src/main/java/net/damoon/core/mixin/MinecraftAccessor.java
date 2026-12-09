//#if MC < 1.19.3
package net.damoon.core.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 옛 버전은 FPS 를 읽는 함수가 없어서 숨은 값을 직접 읽음 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Accessor("fps")
    static int damoon$fps() {
        throw new AssertionError();
    }
}
//#endif
