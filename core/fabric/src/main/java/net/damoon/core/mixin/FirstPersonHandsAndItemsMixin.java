//#if MC >= 26.3
package net.damoon.core.mixin;

import net.damoon.core.common.Cfg;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 1.7 휘두르기 (26.3부터 손 높이 계산이 이 클래스로 옮겨짐): 공격 후 아이템이 내려갔다 올라오는 모션 제거 */
@Mixin(FirstPersonHandsAndItems.class)
public abstract class FirstPersonHandsAndItemsMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"))
    private float damoon$oldSwing(LocalPlayer player, float partialTick) {
        return Cfg.onAnd("oldanim", "swing") ? 1.0F : player.getItemSwapScale(partialTick);
    }
}
//#endif
