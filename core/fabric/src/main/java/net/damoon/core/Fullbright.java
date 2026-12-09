package net.damoon.core;

import net.damoon.core.common.Cfg;
//#if MC >= 1.19
import net.damoon.core.mixin.OptionInstanceAccessor;
//#endif
import net.minecraft.client.Minecraft;

/** 밝기를 최대치 이상으로 올려 어두운 곳도 환하게 */
public final class Fullbright {
    private static boolean applied;
    private static double previous = 0.5;

    private Fullbright() {}

    static void tick(Minecraft mc) {
        boolean want = Cfg.on("fullbright");
        if (want && !applied) {
//#if MC >= 1.19
            previous = mc.options.gamma().get();
//#else
            previous = mc.options.gamma;
//#endif
            set(mc, 15.0);
            applied = true;
        } else if (!want && applied) {
            set(mc, Math.min(1.0, previous));
            applied = false;
        }
    }

    private static void set(Minecraft mc, double value) {
//#if MC >= 1.19
        ((OptionInstanceAccessor) (Object) mc.options.gamma()).damoon$setValue(value);
//#else
        mc.options.gamma = value;
//#endif
    }
}
