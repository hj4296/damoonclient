package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.mixin.KeyMappingAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
//#if MC >= 1.15
import net.minecraft.client.renderer.texture.OverlayTexture;
//#endif
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;

/** 1.7 애니메이션 도우미: 먹는 중 휘두르기, 맞으면 갑옷도 빨갛게 */
public final class OldAnim {
    /** 지금 그리는 갑옷의 주인이 맞은 상태인지 (그리는 스레드 전용) */
    public static boolean armorRed;
    /** 몸에 쓰는 것과 같은 '맞았을 때 빨간색' */
//#if MC >= 1.15
    public static final int RED_OVERLAY = OverlayTexture.pack(OverlayTexture.u(0.0F), OverlayTexture.v(true));
//#endif

    private OldAnim() {}

    /** 먹기·마시기·활 당기기 중에 1.7 처럼 휘두르는 모습을 보여 줄 아이템인지 */
    public static boolean swingsWhileUsing(ItemStack stack) {
        ItemUseAnimation a = stack.getUseAnimation();
        return a == ItemUseAnimation.EAT || a == ItemUseAnimation.DRINK || a == ItemUseAnimation.BOW;
    }

    /**
     * 먹는 중·활 당기는 중 왼쪽 클릭: 원래는 클릭이 그냥 버려짐. 1.7 처럼 휘두르는 모습만 보여 줌
     * (내 화면에서만, 서버에는 아무것도 보내지 않음. 공격도 하지 않음)
     */
    public static void usingSwing(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || !p.isUsingItem()) return;
        if (((KeyMappingAccessor) mc.options.keyAttack).damoon$clickCount() <= 0) return;
        if (!Cfg.onAnd("oldanim", "usingswing") || !swingsWhileUsing(p.getUseItem())) return;
//#if MC >= 26.3
        p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getAttackAnimation(), false);
//#elseif MC >= 1.15
        p.swing(InteractionHand.MAIN_HAND, false);
//#endif
    }
}
