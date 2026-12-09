package net.damoon.core.mixin;

import net.damoon.core.DamoonCore;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 일시정지 화면이 만들어진 뒤 (오프라인 계정이면 '랜에 공개' 끄기) */
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void damoon$init(CallbackInfo ci) {
        DamoonCore.pauseScreen((Screen) (Object) this);
    }
}
