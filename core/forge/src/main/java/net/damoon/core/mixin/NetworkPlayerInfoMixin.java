package net.damoon.core.mixin;

import com.mojang.authlib.GameProfile;
import net.damoon.core.OfflineSkin;
import net.damoon.core.common.Offline;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정: 내 스킨을 런처에서 올린 그림으로 (캐릭터·손·탭 목록 모두 이 값을 씀) */
@Mixin(NetworkPlayerInfo.class)
public abstract class NetworkPlayerInfoMixin {
    @Shadow @Final private GameProfile gameProfile;

    private boolean damoon$mine() {
        return OfflineSkin.isSelf(gameProfile.getId(), gameProfile.getName()) && OfflineSkin.texture() != null;
    }

    @Inject(method = "getLocationSkin", at = @At("HEAD"), cancellable = true)
    private void damoon$skin(CallbackInfoReturnable<ResourceLocation> cir) {
        if (damoon$mine()) cir.setReturnValue(OfflineSkin.texture());
    }

    @Inject(method = "getSkinType", at = @At("HEAD"), cancellable = true)
    private void damoon$model(CallbackInfoReturnable<String> cir) {
        if (damoon$mine()) cir.setReturnValue(Offline.slim() ? "slim" : "default");
    }

    @Inject(method = "hasLocationSkin", at = @At("HEAD"), cancellable = true)
    private void damoon$has(CallbackInfoReturnable<Boolean> cir) {
        if (damoon$mine()) cir.setReturnValue(true);
    }
}
