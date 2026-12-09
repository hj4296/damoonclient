package net.damoon.core.mixin;

import net.damoon.core.common.Offline;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정이 정품 인증 서버에 들어가려 하면: 모장 서버에 묻지 않고 바로 안내 */
@Mixin(ClientHandshakePacketListenerImpl.class)
public abstract class ClientHandshakeMixin {
    @Inject(method = "authenticateServer", at = @At("HEAD"), cancellable = true)
    private void damoon$offline(String serverHash, CallbackInfoReturnable<Component> cir) {
        if (Offline.active()) cir.setReturnValue(Component.literal(Offline.PREMIUM_SERVER));
    }
}
