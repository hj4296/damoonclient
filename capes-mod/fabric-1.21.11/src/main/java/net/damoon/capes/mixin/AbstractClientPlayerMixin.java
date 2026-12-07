package net.damoon.capes.mixin;

import net.damoon.capes.AllCapes;
import net.damoon.capes.core.Cape;
import net.damoon.capes.core.Capes;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 플레이어 스킨 정보의 망토를 바꿔치기 (내 캐릭터: 고른 망토, 다른 사람: 공유 서버에서 받은 망토).
 * 3인칭·인벤토리·겉날개 모두 이 값을 씁니다.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void allcapes$cape(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        Cape cape = Capes.forPlayer(self.getUUID(), self.getGameProfile().name(), self instanceof LocalPlayer);
        if (cape == null) return;
        PlayerSkin skin = cir.getReturnValue();
        Identifier id = AllCapes.textureId(cape.hash);
        ClientAsset.Texture texture = new ClientAsset.ResourceTexture(id, id);
        // 겉날개(elytra)는 비워 두면 망토 그림을 그대로 씀
        cir.setReturnValue(new PlayerSkin(skin.body(), texture, null, skin.model(), skin.secure()));
    }
}
