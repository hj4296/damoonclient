package net.damoon.core.mixin;

import net.damoon.core.common.Combat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 때릴 때: 리치·콤보·상대 정보 기록 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void damoon$attack(Player player, Entity target, CallbackInfo ci) {
        Vec3 eye = player.getEyePosition();
        HitResult hit = Minecraft.getInstance().hitResult;
        Vec3 point = hit instanceof EntityHitResult && ((EntityHitResult) hit).getEntity() == target ? hit.getLocation()
                : target.getBoundingBox().getCenter();
        Combat.onAttack(target, eye.distanceTo(point));
    }
}
