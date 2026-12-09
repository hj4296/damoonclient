package net.damoon.core;

import net.damoon.core.common.Cfg;
//#if MC >= 1.16
import net.minecraft.client.CameraType;
//#endif
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** 자유 시점: 키를 누르는 동안 몸은 그대로, 카메라만 돌아감 */
public final class Freelook {
    private static boolean active;
    private static float yaw, pitch;
//#if MC >= 1.16
    private static CameraType previous;
//#else
    private static int previous = -1;
//#endif

    private Freelook() {}

    public static boolean active() { return active; }

    public static float yaw() { return yaw; }

    public static float pitch() { return pitch; }

    static void tick(Minecraft mc) {
        boolean want = Cfg.on("freelook") && DamoonCore.freelookKey.isDown() && mc.screen == null && mc.player != null;
        if (want && !active) {
            yaw = mc.player.getYRot();
            pitch = mc.player.getXRot();
//#if MC >= 1.16
            previous = null;
            if (Cfg.flag("freelook", "third") && mc.options.getCameraType().isFirstPerson()) {
                previous = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
//#else
            previous = -1;
            if (Cfg.flag("freelook", "third") && mc.options.thirdPersonView == 0) {
                previous = 0;
                mc.options.thirdPersonView = 1;
            }
//#endif
        } else if (!want && active) {
//#if MC >= 1.16
            if (previous != null) mc.options.setCameraType(previous);
            previous = null;
//#else
            if (previous >= 0) mc.options.thirdPersonView = previous;
            previous = -1;
//#endif
        }
        active = want;
    }

    /** 마우스 움직임을 카메라에만 (true = 몸은 돌리지 않음) */
    public static boolean turn(double dy, double dx) {
        if (!active) return false;
        yaw += (float) dy * 0.15F;
        pitch = Mth.clamp(pitch + (float) dx * 0.15F, -90F, 90F);
        return true;
    }
}
