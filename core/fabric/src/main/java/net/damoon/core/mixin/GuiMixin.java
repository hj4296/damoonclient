package net.damoon.core.mixin;

import net.damoon.core.DamoonCore;
import net.damoon.core.DrawImpl;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
//#if MC >= 26.2
import net.minecraft.client.gui.Hud;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#elseif MC >= 1.16
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 1.21
import net.minecraft.client.DeltaTracker;
//#endif

//#if MC >= 26.2
@Mixin(Hud.class)
//#else
@Mixin(Gui.class)
//#endif
public abstract class GuiMixin {
    /** 다문 HUD: 게임 HUD 를 다 그린 뒤 맨 위에 */
//#if MC >= 26.4
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void damoon$hud(GuiGraphics g, CallbackInfo ci) { DamoonCore.hud(new DrawImpl(g)); }
//#elseif MC >= 26.1
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void damoon$hud(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) { DamoonCore.hud(new DrawImpl(g)); }
//#elseif MC >= 1.21
    @Inject(method = "render", at = @At("TAIL"))
    private void damoon$hud(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) { DamoonCore.hud(new DrawImpl(g)); }
//#elseif MC >= 1.20
    @Inject(method = "render", at = @At("TAIL"))
    private void damoon$hud(GuiGraphics g, float delta, CallbackInfo ci) { DamoonCore.hud(new DrawImpl(g)); }
//#elseif MC >= 1.16
    @Inject(method = "render", at = @At("TAIL"))
    private void damoon$hud(PoseStack pose, float delta, CallbackInfo ci) { DamoonCore.hud(new DrawImpl(pose)); }
//#else
    @Inject(method = "render", at = @At("TAIL"))
    private void damoon$hud(float delta, CallbackInfo ci) { DamoonCore.hud(new DrawImpl()); }
//#endif

    /** 십자선 꾸미기가 켜져 있으면 기본 십자선은 그리지 않음 (다문 HUD 가 그림) */
//#if MC >= 26.4
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#elseif MC >= 26.1
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#elseif MC >= 1.21
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#elseif MC >= 1.20.5
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, float partialTick, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#elseif MC >= 1.20
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#elseif MC >= 1.16
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(PoseStack pose, CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#else
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(CallbackInfo ci) {
        if (hideCrosshair()) ci.cancel();
    }
//#endif

    private static boolean hideCrosshair() {
        return Cfg.on("crosshair") && !net.damoon.core.GameImpl.debugScreen(Minecraft.getInstance());
    }
}
