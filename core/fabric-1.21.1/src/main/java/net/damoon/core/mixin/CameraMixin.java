package net.damoon.core.mixin;

import net.damoon.core.Freelook;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 자유 시점: 카메라 각도를 몸 대신 자유 시점 각도로 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float damoon$yaw(Entity entity, float partialTick) {
        return Freelook.active() && entity == Minecraft.getInstance().player ? Freelook.yaw() : entity.getViewYRot(partialTick);
    }

    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float damoon$pitch(Entity entity, float partialTick) {
        return Freelook.active() && entity == Minecraft.getInstance().player ? Freelook.pitch() : entity.getViewXRot(partialTick);
    }
}
