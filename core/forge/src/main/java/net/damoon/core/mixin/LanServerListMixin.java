package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.client.network.LanServerDetector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.InetAddress;

/** 오프라인 계정: 랜 월드를 목록에 안 띄움 */
@Mixin(LanServerDetector.LanServerList.class)
public abstract class LanServerListMixin {
//#if MC >= 1.9
    @Inject(method = "addServer", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "func_77551_a", at = @At("HEAD"), cancellable = true)
//#endif
    private void damoon$noLan(String ping, InetAddress address, CallbackInfo ci) {
        if (Offline.active()) ci.cancel();
    }
}
