package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;

/** C키를 누르고 있으면 줌, 휠로 배율 조절, 부드러운 카메라 */
public final class Zoom {
    private static boolean active;
    private static boolean smoothSet, prevSmooth;
    private static double current = 1.0;

    private Zoom() {}

    public static boolean isActive() { return active; }

    static void tick(Minecraft mc) {
        boolean want = Cfg.on("zoom") && DamoonCore.zoomKey.isDown() && mc.screen == null && mc.player != null;
        if (want && !active) {
            if (Cfg.flag("zoom", "smooth")) {
                prevSmooth = mc.options.smoothCamera;
                mc.options.smoothCamera = true;
                smoothSet = true;
            }
        } else if (!want && active) {
            if (smoothSet) mc.options.smoothCamera = prevSmooth;
            smoothSet = false;
        }
        active = want;
    }

    private static double level() {
        return Math.max(1.5, Math.min(50.0, Cfg.rawNum("set.zoom.level", 4.0)));
    }

    /** GameRenderer#getFov 결과에 곱해짐 (프레임마다 부드럽게 보간) */
    public static float apply(float fov) {
        double target = active ? level() : 1.0;
        current += (target - current) * 0.35;
        if (Math.abs(current - target) < 0.001) current = target;
        return (float) (fov / current);
    }

    /** 줌 중 휠: 배율 조절. true면 핫바 스크롤을 막음 */
    public static boolean onScroll(double amount) {
        if (!active || amount == 0) return false;
        if (!Cfg.flag("zoom", "scroll")) return true;
        double z = level() * (amount > 0 ? 1.2 : 1 / 1.2);
        Cfg.raw("set.zoom.level", String.valueOf(Math.max(1.5, Math.min(50.0, z))));
        return true;
    }
}
