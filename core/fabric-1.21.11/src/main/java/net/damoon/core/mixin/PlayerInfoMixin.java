package net.damoon.core.mixin;

import net.damoon.core.OfflineSkin;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import com.mojang.authlib.GameProfile;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오프라인 계정: 내 스킨을 런처에서 올린 그림으로 (캐릭터·손·탭 목록 모두 이 값을 씀) */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
    @Shadow @Final private GameProfile profile;

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void damoon$offlineSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin s = OfflineSkin.apply(profile.id(), cir.getReturnValue());
        if (s != cir.getReturnValue()) cir.setReturnValue(s);
    }
}
