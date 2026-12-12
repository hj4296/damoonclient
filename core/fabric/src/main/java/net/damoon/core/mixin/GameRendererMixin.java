package net.damoon.core.mixin;

//#if MC >= 1.15
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
import net.damoon.core.MotionBlur;
import net.damoon.core.RenderScaler;
//#if MC < 1.21.11
import net.damoon.core.OldSneak;
//#endif
import net.damoon.core.Zoom;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Camera;
//#if MC >= 1.21
import net.minecraft.client.DeltaTracker;
//#endif
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
//#if MC < 1.21.11
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
//#if MC < 1.21.11
import org.spongepowered.asm.mixin.injection.Redirect;
//#endif
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
//#if MC < 26.1
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
//#endif
//#if MC < 1.21.2
    private void damoon$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue((double) Zoom.apply((float) (double) cir.getReturnValue()));
//#else
    private void damoon$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(Zoom.apply(cir.getReturnValue()));
//#endif
    }

    /** 흔들림 없애기: 맞을 때 화면 흔들림 */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
//#if MC >= 26.1
    private void damoon$noHurtCam(net.minecraft.client.renderer.state.level.CameraRenderState state, PoseStack pose, CallbackInfo ci) {
//#elseif MC >= 1.15
    private void damoon$noHurtCam(PoseStack pose, float partialTick, CallbackInfo ci) {
//#else
    private void damoon$noHurtCam(float partialTick, CallbackInfo ci) {
//#endif
        if (Cfg.on("nohurtcam")) ci.cancel();
    }

    /** 렌더 해상도 자동 조절: 월드를 그리기 직전에 작은 버퍼로 바꿈 */
//#if MC >= 26.3
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    private void damoon$scaleBegin(CallbackInfo ci) {
//#elseif MC >= 1.21
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void damoon$scaleBegin(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
//#else
//#if MC >= 1.20.5 || MC < 1.15
    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJ)V"))
//#else
    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V"))
//#endif
    private void damoon$scaleBegin(float partialTick, long nanos, boolean tick, CallbackInfo ci) {
//#endif
        RenderScaler.begin(Minecraft.getInstance());
    }

//#if MC < 1.21.5
    /** 렌더 해상도 자동 조절: 손을 그리기 직전에 작은 버퍼·그리는 영역이 맞는지 확인 */
    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void damoon$scaleHand(CallbackInfo ci) {
        RenderScaler.beforeHand();
    }
//#endif

    /** 모션 블러: 월드(손 포함)를 다 그린 직후, GUI를 그리기 전 (먼저 렌더 해상도 조절을 끝내 원래 버퍼로 되돌림) */
//#if MC >= 26.3
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V", shift = At.Shift.AFTER))
    private void damoon$motionBlur(CallbackInfo ci) {
//#elseif MC >= 1.21
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V", shift = At.Shift.AFTER))
    private void damoon$motionBlur(DeltaTracker deltaTracker, boolean tick, CallbackInfo ci) {
//#else
//#if MC >= 1.20.5 || MC < 1.15
    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJ)V", shift = At.Shift.AFTER))
//#else
    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V", shift = At.Shift.AFTER))
//#endif
    private void damoon$motionBlur(float partialTick, long nanos, boolean tick, CallbackInfo ci) {
//#endif
        RenderScaler.end(Minecraft.getInstance());
        MotionBlur.afterLevel(Minecraft.getInstance());
//#if MC < 1.21.11
    }

    /* 1.7 웅크리기: 바라보는 블록·엔티티를 화면과 같은 눈높이에서 고름 (켰을 때만) */

//#if MC >= 1.20.5
    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
//#else
    @Redirect(method = "pick(F)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
//#endif
    private Vec3 damoon$pickEye(Entity e, float partialTick) {
        return OldSneak.eyePosition(e, partialTick);
    }

//#if MC >= 1.20.5
    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
//#else
    @Redirect(method = "pick(F)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
//#endif
    private HitResult damoon$pickBlock(Entity e, double range, float partialTick, boolean fluids) {
        return OldSneak.pick(e, range, partialTick, fluids);
//#endif
    }
}
