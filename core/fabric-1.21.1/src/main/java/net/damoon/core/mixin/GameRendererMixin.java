package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.damoon.core.MotionBlur;
import net.damoon.core.OldSneak;
import net.damoon.core.Zoom;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void damoon$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue((double) Zoom.apply((float) (double) cir.getReturnValue()));
    }

    /** 흔들림 없애기: 맞을 때 화면 흔들림 */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void damoon$noHurtCam(PoseStack pose, float partialTick, CallbackInfo ci) {
        if (Cfg.on("nohurtcam")) ci.cancel();
    }

    /** 모션 블러: 월드(손 포함)를 다 그린 직후, GUI를 그리기 전 */
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void damoon$motionBlur(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
        MotionBlur.afterLevel(Minecraft.getInstance());
    }

    /* 1.7 웅크리기: 바라보는 블록·엔티티를 화면과 같은 눈높이에서 고름 (켰을 때만) */

    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 damoon$pickEye(Entity e, float partialTick) {
        return OldSneak.eyePosition(e, partialTick);
    }

    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult damoon$pickBlock(Entity e, double range, float partialTick, boolean fluids) {
        return OldSneak.pick(e, range, partialTick, fluids);
    }
}
