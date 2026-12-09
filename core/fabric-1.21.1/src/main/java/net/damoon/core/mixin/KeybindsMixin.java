package net.damoon.core.mixin;

import net.damoon.core.OldAnim;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.7 애니메이션: 먹는 중·활 당기는 중 왼쪽 클릭하면 휘두르는 모습 (키 처리 직전에 클릭만 봄) */
@Mixin(Minecraft.class)
public abstract class KeybindsMixin {
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void damoon$usingSwing(CallbackInfo ci) {
        OldAnim.usingSwing((Minecraft) (Object) this);
    }
}
