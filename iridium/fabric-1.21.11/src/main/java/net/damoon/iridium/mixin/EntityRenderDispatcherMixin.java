package net.damoon.iridium.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.damoon.iridium.Culling;
import net.damoon.iridium.IridiumMixinPlugin;
import net.damoon.iridium.terrain.DepthCulling;
import net.damoon.iridium.tick.TickCull;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 그릴 엔티티 고르기: 바닐라가 그리겠다고 한 것 중에서 먼 것·벽 뒤에 가려진 것·지형에 완전히 가려진 것은 렌더 상태를 만들지 않음
 * (모델·애니메이션 계산 자체를 건너뜀). 남은 것은 이번 프레임에 그렸다고 표시 (안 보이는 엔티티 틱 줄이기용).
 * 엔티티마다 프레임마다 불리므로 감싸기·콜백 객체를 만들지 않는 방식(반환값 고치기)으로 붙임.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
    private boolean iridium$cull(boolean visible, @Local(argsOnly = true) Entity entity, @Local(argsOnly = true, ordinal = 0) double camX,
                                 @Local(argsOnly = true, ordinal = 1) double camY, @Local(argsOnly = true, ordinal = 2) double camZ) {
        if (!visible) return false;
        if (Culling.shouldCullEntity(entity, camX, camY, camZ)) return false;
        if (!IridiumMixinPlugin.TERRAIN_REPLACED && DepthCulling.entityHidden((EntityRenderDispatcher) (Object) this, entity, camX, camY, camZ)) return false;
        TickCull.markDrawn(entity);
        return true;
    }
}
