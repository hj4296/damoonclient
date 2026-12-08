package net.damoon.core.mixin;

import net.damoon.core.common.Cfg;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 십자선 꾸미기가 켜져 있으면 기본 십자선은 그리지 않음 (다문 HUD 가 그림) */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void damoon$crosshair(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (Cfg.on("crosshair") && !Minecraft.getInstance().gui.getDebugOverlay().showDebugScreen()) ci.cancel();
    }
}
