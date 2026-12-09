package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.client.server.IntegratedServer;
//#if MC >= 26.3
import net.minecraft.server.MinecraftServer;
//#endif
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정: 랜 공개 막기 (버튼, /publish 명령 모두) */
@Mixin(IntegratedServer.class)
public abstract class IntegratedServerMixin {
//#if MC >= 26.3
    @Inject(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;ZI)Z", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan(MinecraftServer.MultiplayerScope scope, boolean cheats, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }

    @Inject(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;I)Z", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan2(MinecraftServer.MultiplayerScope scope, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }
//#elseif MC >= 26.2
    @Inject(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;Lnet/minecraft/world/level/GameType;ZI)Z", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan(net.minecraft.server.MinecraftServer.MultiplayerScope scope, GameType mode, boolean cheats, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }

    @Inject(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;I)Z", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan2(net.minecraft.server.MinecraftServer.MultiplayerScope scope, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }
//#else
    @Inject(method = "publishServer", at = @At("HEAD"), cancellable = true)
    private void damoon$noLan(GameType mode, boolean cheats, int port, CallbackInfoReturnable<Boolean> cir) {
        if (Offline.active()) cir.setReturnValue(false);
    }
//#endif
}
