package net.damoon.core.mixin;

import com.mojang.authlib.GameProfile;
import net.damoon.core.GameImpl;
import net.damoon.core.OfflineSkin;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#if MC >= 1.21.9
import net.minecraft.world.entity.player.PlayerSkin;
//#elseif MC >= 1.20.2
import net.minecraft.client.resources.PlayerSkin;
//#else
import net.minecraft.resources.Identifier;
//#endif

/** 오프라인 계정: 내 스킨을 런처에서 올린 그림으로 (캐릭터·손·탭 목록 모두 이 값을 씀) */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
    @Shadow @Final private GameProfile profile;

//#if MC >= 1.20.2
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void damoon$offlineSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin s = OfflineSkin.apply(GameImpl.profileId(profile), cir.getReturnValue());
        if (s != cir.getReturnValue()) cir.setReturnValue(s);
    }
//#else
    @Inject(method = "getSkinLocation", at = @At("RETURN"), cancellable = true)
    private void damoon$offlineSkin(CallbackInfoReturnable<Identifier> cir) {
        Identifier s = OfflineSkin.texture(GameImpl.profileId(profile), cir.getReturnValue());
        if (s != cir.getReturnValue()) cir.setReturnValue(s);
    }

    @Inject(method = "getModelName", at = @At("RETURN"), cancellable = true)
    private void damoon$offlineModel(CallbackInfoReturnable<String> cir) {
        String s = OfflineSkin.model(GameImpl.profileId(profile), cir.getReturnValue());
        if (!s.equals(cir.getReturnValue())) cir.setReturnValue(s);
    }
//#endif
}
