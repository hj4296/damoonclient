package net.damoon.iridium.mixin;

import net.damoon.iridium.Culling;
import net.damoon.iridium.tick.TickCull;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 설정한 거리보다 먼 엔티티는 렌더 상태를 만들지 않음 (모델·애니메이션 계산 자체를 건너뜀) */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void iridium$distanceCull(E entity, Frustum frustum, double camX, double camY, double camZ,
                                                         CallbackInfoReturnable<Boolean> cir) {
        if (Culling.shouldCullEntity(entity, camX, camY, camZ)) cir.setReturnValue(false);
    }

    /** 그리기로 한 엔티티는 이번 프레임에 보였다고 표시 (안 보이는 엔티티 틱 줄이기용) */
    @Inject(method = "shouldRender", at = @At("RETURN"))
    private <E extends Entity> void iridium$markDrawn(E entity, Frustum frustum, double camX, double camY, double camZ,
                                                     CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) TickCull.markDrawn(entity);
    }
}
