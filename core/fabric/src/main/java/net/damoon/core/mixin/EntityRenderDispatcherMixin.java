package net.damoon.core.mixin;

import net.damoon.core.Culling;
import net.damoon.core.common.Occlusion;
import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 멀리 있거나 벽 뒤에 가려진 몹·아이템, 멀리 있는 플레이어는 그리지 않음 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
//#if MC >= 26.3
    private void damoon$distance(Entity entity, Frustum frustum, double camX, double camY, double camZ, float partialTick, CallbackInfoReturnable<Boolean> cir) {
//#else
    private void damoon$distance(Entity entity, Frustum frustum, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir) {
//#endif
        net.damoon.core.Smoke.entityRender++;
        if (!Perf.entities && !Perf.occludeEntities) return;
        int kind = Culling.kind(entity);
        if (kind < 0) return;
        if (Perf.cullEntity(kind, entity.distanceToSqr(camX, camY, camZ))
                || kind != 2 && Perf.occludeEntities && Occlusion.hidden(entity)) cir.setReturnValue(false);
    }

}
