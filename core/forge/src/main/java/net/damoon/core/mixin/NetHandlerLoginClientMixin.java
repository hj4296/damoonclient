package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.login.server.S01PacketEncryptionRequest;
import net.minecraft.util.ChatComponentText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 오프라인 계정이 정품 인증 서버에 들어가려 하면: 모장 서버에 묻지 않고 바로 안내 */
@Mixin(NetHandlerLoginClient.class)
public abstract class NetHandlerLoginClientMixin {
    @Shadow @Final private NetworkManager networkManager;

    @Inject(method = "handleEncryptionRequest", at = @At("HEAD"), cancellable = true)
    private void damoon$offline(S01PacketEncryptionRequest packet, CallbackInfo ci) {
        if (!Offline.active()) return;
        networkManager.closeChannel(new ChatComponentText(Offline.PREMIUM_SERVER));
        ci.cancel();
    }
}
