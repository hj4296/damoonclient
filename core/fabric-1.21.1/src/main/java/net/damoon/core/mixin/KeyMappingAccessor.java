package net.damoon.core.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 아직 처리하지 않은 클릭 수 (먹는 중 휘두르기에서 클릭을 빼앗지 않고 보기만 함) */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("clickCount")
    int damoon$clickCount();
}
