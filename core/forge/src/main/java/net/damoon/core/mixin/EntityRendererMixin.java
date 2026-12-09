package net.damoon.core.mixin;

import net.damoon.core.Freelook;
import net.damoon.core.MotionBlur;
import net.damoon.core.OldSneak;
import net.damoon.core.RenderScaler;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    /** 흔들림 없애기: 맞을 때 화면 흔들림 */
    @Inject(method = "hurtCameraEffect", at = @At("HEAD"), cancellable = true)
    private void damoon$noHurtCam(float partialTicks, CallbackInfo ci) {
        if (Cfg.on("nohurtcam")) ci.cancel();
    }

    /** 렌더 해상도 자동 조절: 월드를 그리기 직전에 작은 화면 버퍼로 바꿈 */
    @Inject(method = "updateCameraAndRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V"))
    private void damoon$scaleBegin(float partialTicks, long nanoTime, CallbackInfo ci) {
        RenderScaler.begin();
    }

    /** 모션 블러: 월드(손 포함)를 다 그린 직후, HUD를 그리기 전 (먼저 렌더 해상도 조절을 끝내 원래 버퍼로 되돌림) */
    @Inject(method = "updateCameraAndRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER))
    private void damoon$motionBlur(float partialTicks, long nanoTime, CallbackInfo ci) {
        RenderScaler.end();
        MotionBlur.afterWorld();
    }

    /* 1.7 웅크리기: 화면 눈높이만 1.7 처럼 부드럽게 (OldSneak 참고) */

    @Inject(method = "orientCamera", at = @At("HEAD"))
    private void damoon$cameraTick(float partialTicks, CallbackInfo ci) {
        OldSneak.partialTicks = partialTicks;
        net.damoon.core.Smoke.camera++;
    }

    @Redirect(method = "orientCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getEyeHeight()F"))
    private float damoon$eyeHeight(Entity e) {
        return OldSneak.eyeHeight(e);
    }

    /* 자유 시점: 카메라 각도를 몸 대신 자유 시점 각도로 */

    private static boolean damoon$free(Entity e) {
        return Freelook.active() && e == Minecraft.getMinecraft().thePlayer;
    }

    @Redirect(method = "orientCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;rotationYaw:F"))
    private float damoon$yaw(Entity e) {
        return damoon$free(e) ? Freelook.yaw() : e.rotationYaw;
    }

    @Redirect(method = "orientCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;prevRotationYaw:F"))
    private float damoon$prevYaw(Entity e) {
        return damoon$free(e) ? Freelook.yaw() : e.prevRotationYaw;
    }

    @Redirect(method = "orientCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;rotationPitch:F"))
    private float damoon$pitch(Entity e) {
        return damoon$free(e) ? Freelook.pitch() : e.rotationPitch;
    }

    @Redirect(method = "orientCamera", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;prevRotationPitch:F"))
    private float damoon$prevPitch(Entity e) {
        return damoon$free(e) ? Freelook.pitch() : e.prevRotationPitch;
    }
}
