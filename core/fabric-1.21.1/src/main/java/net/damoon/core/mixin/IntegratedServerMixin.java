package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정: 랜 공개 막기 (버튼, /publish 명령 모두) */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
    @Inject(method = "publishServer", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan(GameType mode, boolean cheats, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }
}
