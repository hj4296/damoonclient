package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;

/** 자유 시점: 키를 누르는 동안 몸은 그대로, 카메라만 돌아감 */
public final class Freelook {
    private static boolean active;
    private static float yaw, pitch;
    private static int previous = -1;

    private Freelook() {}

    public static boolean active() { return active; }

    public static float yaw() { return yaw; }

    public static float pitch() { return pitch; }

    static void tick(Minecraft mc) {
        boolean want = Cfg.on("freelook") && DamoonCore.freelookKey.getKeyCode() != 0 && DamoonCore.freelookKey.isKeyDown()
                && mc.currentScreen == null && mc.thePlayer != null;
        if (want && !active) {
            yaw = mc.thePlayer.rotationYaw;
            pitch = mc.thePlayer.rotationPitch;
            previous = -1;
            if (Cfg.flag("freelook", "third") && mc.gameSettings.thirdPersonView == 0) {
                previous = 0;
                mc.gameSettings.thirdPersonView = 1;
            }
        } else if (!want && active) {
            if (previous >= 0) mc.gameSettings.thirdPersonView = previous;
            previous = -1;
        }
        active = want;
    }

    /** Entity#setAngles 대신 (true = 몸은 돌리지 않음) */
    public static boolean turn(float dyaw, float dpitch) {
        if (!active) return false;
        yaw += dyaw * 0.15F;
        pitch = MathHelper.clamp_float(pitch - dpitch * 0.15F, -90F, 90F);
        return true;
    }
}
