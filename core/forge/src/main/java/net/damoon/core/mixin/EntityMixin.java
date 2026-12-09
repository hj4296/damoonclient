package net.damoon.core.mixin;

import net.damoon.core.Freelook;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 자유 시점 중에는 마우스로 몸을 돌리지 않고 카메라만 돌림 */
@Mixin(Entity.class)
public abstract class EntityMixin {
//#if MC >= 1.10
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "setAngles", at = @At("HEAD"), cancellable = true)
//#endif
    private void damoon$freelook(float yaw, float pitch, CallbackInfo ci) {
        if ((Object) this == Minecraft.getMinecraft().thePlayer && Freelook.turn(yaw, pitch)) ci.cancel();
    }
}
