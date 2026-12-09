package net.damoon.core.mixin;

import net.damoon.core.Freelook;
import net.damoon.core.OldSneak;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 자유 시점: 카메라 각도를 몸 대신 자유 시점 각도로 / 1.7 웅크리기: 카메라 눈높이 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private Entity entity;
    @Shadow
    private float eyeHeight;
    @Shadow
    private float eyeHeightOld;

    @Unique
    private boolean damoon$oldSneak;
    @Unique
    private float damoon$target;

    /* 1.7 웅크리기 (OldSneak 참고): 카메라가 따라갈 높이와 빠르기만 바꿈 */

    @Inject(method = "tick", at = @At("HEAD"))
    private void damoon$sneakBegin(CallbackInfo ci) {
        damoon$oldSneak = OldSneak.begin(entity);
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getEyeHeight()F"))
    private float damoon$sneakTarget(Entity e) {
        damoon$target = damoon$oldSneak ? OldSneak.target(e) : e.getEyeHeight();
        return damoon$target;
    }

    @ModifyConstant(method = "tick", constant = @Constant(floatValue = 0.5F))
    private float damoon$sneakSpeed(float original) {
        return damoon$oldSneak ? OldSneak.speed(entity, eyeHeight, damoon$target, original) : original;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void damoon$sneakEnd(CallbackInfo ci) {
        if (damoon$oldSneak) OldSneak.cameraEye(eyeHeightOld, eyeHeight);
    }

    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float damoon$yaw(Entity entity, float partialTick) {
        return Freelook.active() && entity == Minecraft.getInstance().player ? Freelook.yaw() : entity.getViewYRot(partialTick);
    }

    @Redirect(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float damoon$pitch(Entity entity, float partialTick) {
        return Freelook.active() && entity == Minecraft.getInstance().player ? Freelook.pitch() : entity.getViewXRot(partialTick);
    }
}
