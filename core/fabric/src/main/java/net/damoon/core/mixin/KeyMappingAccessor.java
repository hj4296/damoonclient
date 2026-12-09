package net.damoon.core.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//#if MC < 1.21.9
import java.util.Map;
//#endif

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    /** 아직 처리하지 않은 클릭 수 (먹는 중 휘두르기에서 클릭을 빼앗지 않고 보기만 함) */
    @Accessor("clickCount")
    int damoon$clickCount();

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
