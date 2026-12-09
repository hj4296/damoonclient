package net.damoon.core.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//#if MC < 1.21.9
import java.util.Map;
//#endif

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
//#if MC < 1.15
    @Accessor("isDown")
    void damoon$setDown(boolean down);

//#endif
//#if MC < 1.21.9
    /** 조작 설정 화면의 분류 순서 */
    @Accessor("CATEGORY_SORT_ORDER")
    static Map<String, Integer> damoon$categoryOrder() { throw new AssertionError(); }
//#endif
}
