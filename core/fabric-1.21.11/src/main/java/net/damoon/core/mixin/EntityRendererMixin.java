package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 먼 이름표 숨기기 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "shouldShowName", at = @At("HEAD"), cancellable = true)
    private void damoon$farName(Entity entity, double distSq, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.hideNametag(distSq)) cir.setReturnValue(false);
    }
}
