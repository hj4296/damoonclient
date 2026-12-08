package net.damoon.core.mixin;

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

/** 다문 최적화: 멀리 있는 몹·아이템·플레이어는 그리지 않음 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void damoon$distance(Entity entity, Frustum frustum, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (!Perf.entities) return;
        int kind = kind(entity);
        if (kind < 0) return;
        if (Perf.cullEntity(kind, entity.distanceToSqr(camX, camY, camZ))) cir.setReturnValue(false);
    }

    private static int kind(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (e == mc.getCameraEntity() || e.isCurrentlyGlowing()) return -1;
        if (mc.player != null && (e.hasPassenger(mc.player) || mc.player.getVehicle() == e)) return -1;
        if (e instanceof Player) return 2;
        if (e instanceof EnderDragon || e instanceof WitherBoss) return -1;
        if (e instanceof LivingEntity) return 0;
        if (e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof HangingEntity) return 1;
        return -1;
    }
}
