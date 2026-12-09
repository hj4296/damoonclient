package net.damoon.core;

import net.damoon.core.common.Damoon;
import net.damoon.core.common.ui.MenuUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
//#if MC >= 1.21.9
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
//#endif

/**
 * 버전 확인용 시험 모드 (-Ddamoon.smoke=true 일 때만). 첫 화면 → 다문 메뉴 → 새 월드 → HUD → 게임 안 메뉴 순서로
 * 저절로 지나가며 로그에 "DAMOON-SMOKE" 줄을 남기고 끝나면 게임을 닫음. 밖에서 그 줄을 보고 화면을 찍음.
 */
public final class Smoke {
    public static final boolean ON = Boolean.getBoolean("damoon.smoke");
    /** 각 연결 지점이 실제로 불린 횟수 (믹스인이 이 버전에서 제대로 붙었는지) */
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
            mc.stop();
        }
    }

    private static void log(String s) {
        DamoonCore.LOG.info("DAMOON-SMOKE " + s);
    }

    private static void step(Minecraft mc) {
        if (mc.getOverlay() != null) return; // 아직 불러오는 중
        if (wait > 0) { wait--; return; }
        switch (stage) {
            case 0:
                if (mc.screen == null) return;
                log("title " + mc.screen.getClass().getSimpleName());
                wait = 60; stage = 1;
                break;
            case 1:
                Damoon.open(new MenuUi(), null);
                log("menu");
                wait = 60; stage = 2;
                break;
            case 2:
                mc.options.pauseOnLostFocus = false;
                mc.setScreen(new SelectWorldScreen(new TitleScreen()));
                wait = 20; stage = 3; tries = 0;
                break;
            case 3:
                if (mc.level != null && mc.player != null) {
                    log("joined");
                    wait = 300; stage = 4;
                    // 성능 측정도 켜져 있으면 여기서 시험 모드는 멈추고 측정에 맡김 (측정이 끝나면 게임을 닫음)
                    if (Boolean.getBoolean("damoon.bench")) stage = -1;
                    return;
                }
                if (++tries > 3000) throw new IllegalStateException("월드에 들어가지 못함");
                if (tries % 20 == 0 && mc.screen != null) pressCreate(mc);
                break;
            case 4:
                if (mc.screen != null) mc.setScreen(null);
                log("world hud=" + hud);
                wait = 60; stage = 5;
                break;
            case 5:
                Damoon.open(new MenuUi(), null);
                log("ingame-menu");
                wait = 60; stage = 6;
                break;
            case 6:
                mc.setScreen(null);
                log("done mc=" + Damoon.platform.mcVersion() + " hud=" + hud + " camera=" + camera + " world=" + worldRender
                        + " entity=" + entityRender + " ticks=" + ticks);
                stage = -1;
                mc.stop();
                break;
            default:
        }
    }

    /** 지금 화면에서 '새 월드 만들기' 버튼을 찾아 누름 (월드 고르기 화면 → 월드 만들기 화면 → 만들기) */
    private static void pressCreate(Minecraft mc) {
        for (GuiEventListener l : mc.screen.children()) {
            if (!(l instanceof AbstractButton)) continue;
            AbstractButton b = (AbstractButton) l;
            if (!b.active || !DamoonCore.isKey(b, "selectWorld.create")) continue;
            log("press " + mc.screen.getClass().getSimpleName());
//#if MC >= 1.20.2
            // 측정할 때는 매번 같은 지형이 나오게 시드를 고정
            String seed = System.getProperty("damoon.smoke.seed");
            if (seed != null && mc.screen instanceof net.minecraft.client.gui.screens.worldselection.CreateWorldScreen)
                ((net.minecraft.client.gui.screens.worldselection.CreateWorldScreen) mc.screen).getUiState().setSeed(seed);
//#endif
//#if MC >= 1.21.9
            b.onPress(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0));
//#else
            b.onPress();
//#endif
            return;
        }
    }
}
