package net.damoon.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.damoon.core.PauseKey;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 게임 메뉴 키 변경 ({@link PauseKey}) */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    /** 게임 메뉴 키를 다른 키로 바꿨으면 ESC 로는 메뉴를 열지 않음 */
    @WrapWithCondition(method = "keyPress", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;pauseGame(Z)V"))
    private boolean damoon$escPause(Minecraft mc, boolean pauseOnly) {
        return PauseKey.escOpensMenu();
    }

    /** 게임 메뉴가 열린 상태에서 바꾼 키를 다시 누르면 게임으로 돌아감 */
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void damoon$closePause(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (action == 1 && window == Minecraft.getInstance().getWindow().handle()
                && PauseKey.closeWithKey(event)) {
            ci.cancel();
        }
    }
}
