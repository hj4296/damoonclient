package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;

/**
 * 1.7 웅크리기: 1.8 은 웅크리는 순간 화면이 0.08칸 '뚝' 내려가고 일어날 때도 '뚝' 올라옴.
 * 1.7.10 원래 코드는 웅크리면 높이 보정값을 0.2 로 맞춘 뒤 움직일 때 0.4 를 곱해서(= 0.08)
 * 한 틱 동안 부드럽게 내려가고, 일어서면 틱마다 0.4 배로 줄어서(0.08 → 0.032 → 0.0128 …) 천천히 올라옴.
 * 그 값을 그대로 따라 하고, 화면(카메라)에만 씀. 조준·서버 판정은 1.8 그대로.
 */
public final class OldSneak {
    /** 웅크렸을 때 내려가는 높이 (1.8 과 같음) */
    static final float DROP = 0.08F;
    private static float cur, prev;
    /** 지금 그리는 화면의 틱 사이 비율 (orientCamera 에서 받아 둠) */
    public static float partialTicks;

    private OldSneak() {}

    /** 틱마다 (게임이 멈춰 있지 않을 때) */
    static void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.isGamePaused()) return;
        prev = cur;
        if (p.isSneaking()) cur = DROP;
        else {
            cur *= 0.4F;
            if (cur < 0.0005F) cur = 0;
        }
    }

    /** 화면에 쓸 눈높이. 1.8 이 바로 뺀 0.08 을 되돌리고 1.7 처럼 부드럽게 뺌 */
    public static float eyeHeight(Entity e) {
        float h = e.getEyeHeight();
        Minecraft mc = Minecraft.getMinecraft();
        if (e != mc.thePlayer || !Cfg.onAnd("oldanim", "sneak") || mc.thePlayer.isPlayerSleeping()) return h;
        if (e.isSneaking()) h += DROP;
        return h - (prev + (cur - prev) * partialTicks);
    }
}
