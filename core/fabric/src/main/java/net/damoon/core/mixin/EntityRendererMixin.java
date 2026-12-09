package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
//#if MC < 1.21.2
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
//#endif
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
//#if MC < 1.21.2
import org.spongepowered.asm.mixin.Final;
//#endif
import org.spongepowered.asm.mixin.Mixin;
//#if MC < 1.21.2
import org.spongepowered.asm.mixin.Shadow;
//#endif
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 먼 이름표 숨기기 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
//#if MC < 1.21.2
    @Shadow @Final protected EntityRenderDispatcher entityRenderDispatcher;

//#endif
    @Inject(method = "shouldShowName", at = @At("HEAD"), cancellable = true)
//#if MC < 1.21.2
    private void damoon$farName(Entity entity, CallbackInfoReturnable<Boolean> cir) {
//#if MC >= 1.15
        if (Perf.nametags && Perf.hideNametag(entityRenderDispatcher.distanceToSqr(entity))) cir.setReturnValue(false);
//#else
        if (Perf.nametags && Perf.hideNametag(entityRenderDispatcher.distanceToSqr(entity.x, entity.y, entity.z))) cir.setReturnValue(false);
//#endif
//#else
    private void damoon$farName(Entity entity, double distSq, CallbackInfoReturnable<Boolean> cir) {
        if (Perf.hideNametag(distSq)) cir.setReturnValue(false);
//#endif
    }
}
