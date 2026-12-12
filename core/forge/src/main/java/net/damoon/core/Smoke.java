package net.damoon.core;

import net.damoon.core.common.Damoon;
import net.damoon.core.common.ui.MenuUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

/**
 * 버전 확인용 시험 모드 (-Ddamoon.smoke=true 일 때만). 첫 화면 → 다문 메뉴 → 새 평지 월드 → HUD → 웅크리기 → 게임 안 메뉴
 * 순서로 저절로 지나가며 로그에 "DAMOON-SMOKE" 줄을 남기고 끝나면 게임을 닫음. 밖에서 그 줄을 보고 화면을 찍음.
 */
public final class Smoke {
    public static final boolean ON = Boolean.getBoolean("damoon.smoke");
    /** 각 연결 지점이 실제로 불린 횟수 (믹스인·이벤트가 이 버전에서 제대로 붙었는지) */
    public static int hud, camera, worldRender, entityRender;
    private static int stage, wait, tries, ticks;

    private Smoke() {}

    static void tick(Minecraft mc) {
        if (!ON || stage < 0) return;
        ticks++;
        try {
            step(mc);
        } catch (Throwable t) {
            log("error " + t);
            DamoonCore.LOG.error("DAMOON-SMOKE error", t);
            stage = -1;
            mc.shutdown();
        }
    }

    private static void log(String s) {
        DamoonCore.LOG.info("DAMOON-SMOKE " + s);
    }

    private static void step(Minecraft mc) {
        if (wait > 0) { wait--; return; }
        switch (stage) {
            case 0:
                if (mc.currentScreen == null) return;
                log("title " + mc.currentScreen.getClass().getSimpleName());
                wait = 60; stage = 1;
                break;
            case 1:
                Damoon.open(new MenuUi(), null);
                log("menu");
                wait = 60; stage = 2;
                break;
            case 2:
                mc.gameSettings.pauseOnLostFocus = false;
                mc.displayGuiScreen(null);
                String name = "damoon-smoke-" + System.currentTimeMillis();
                log("create " + name);
                // 시드를 주면 나무가 있는 보통 월드 (나뭇잎 확인용), 없으면 평평한 월드
                String seed = System.getProperty("damoon.smoke.seed");
                mc.launchIntegratedServer(name, name, new WorldSettings(seed == null ? 0L : seed.hashCode(), WorldSettings.GameType.CREATIVE, false, false, seed == null ? WorldType.FLAT : WorldType.DEFAULT));
                stage = 3; tries = 0;
                break;
            case 3:
                if (mc.theWorld != null && mc.thePlayer != null) {
                    log("joined");
                    wait = 300; stage = 4;
                    return;
                }
                if (++tries > 3000) throw new IllegalStateException("월드에 들어가지 못함");
                break;
            case 4:
                if (mc.currentScreen != null) mc.displayGuiScreen(null);
                log("world hud=" + hud);
                wait = 60; stage = 5;
                break;
            case 5:
                // 1.7 웅크리기: 웅크리고 있다가 일어서며 화면 눈높이를 남김 (일어설 때 천천히 올라오는지)
                if (mc.currentScreen != null) mc.displayGuiScreen(null);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), true);
                wait = 20; stage = 6;
                break;
            case 6:
                log(eye("sneak", mc));
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), false);
                wait = 1; stage = 7;
                break;
            case 7:
                log(eye("stand", mc));
                Damoon.open(new MenuUi(), null);
                log("ingame-menu");
                wait = 60; stage = 8;
                break;
            case 8:
                mc.displayGuiScreen(null);
                log("done mc=" + Damoon.platform.mcVersion() + " hud=" + hud + " camera=" + camera + " world=" + worldRender
                        + " entity=" + entityRender + " ticks=" + ticks);
                stage = -1;
                mc.shutdown();
                break;
            default:
        }
    }

    /** 화면 눈높이(1.7 웅크리기 적용)와 원래 눈높이 */
    private static String eye(String what, Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        return String.format(java.util.Locale.ROOT, "%s camera=%.3f vanilla=%.3f", what, OldSneak.eyeHeight(p), p.getEyeHeight());
    }
}
