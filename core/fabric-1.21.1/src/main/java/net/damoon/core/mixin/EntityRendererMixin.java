package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 먼 이름표 숨기기 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Shadow @Final protected EntityRenderDispatcher entityRenderDispatcher;

    @Inject(method = "shouldShowName", at = @At("HEAD"), cancellable = true)
    private void damoon$farName(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.nametags && Perf.hideNametag(entityRenderDispatcher.distanceToSqr(entity))) cir.setReturnValue(false);
    }
}
