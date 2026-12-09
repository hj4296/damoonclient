//#if MC >= 1.9
package net.damoon.core;

import net.damoon.core.mixin.ParticleAccessor;
import net.minecraft.client.particle.Particle;

/** 파티클 위치 읽기. 믹스인 안에서 다른 믹스인(접근용 인터페이스)으로 바로 바꾸면 1.12 의 옛 믹스인이 거부해서 여기서 함 */
public final class ParticlePos {
    private ParticlePos() {}

    public static double x(Particle p) {
        return ((ParticleAccessor) p).damoon$x();
    }

    public static double y(Particle p) {
        return ((ParticleAccessor) p).damoon$y();
    }

    public static double z(Particle p) {
        return ((ParticleAccessor) p).damoon$z();
    }
}
//#endif
