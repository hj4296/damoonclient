package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.WorldSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정: 랜 공개 막기 (버튼, /publish 명령 모두) */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
    @Inject(method = "shareToLAN", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan(WorldSettings.GameType type, boolean cheats, CallbackInfoReturnable<String> cir) {
        if (Offline.active()) cir.setReturnValue(null);
    }
}
