//#if MC >= 1.9
package net.damoon.core.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.9부터 파티클은 엔티티가 아니고 위치가 숨겨져 있음: 화면 뒤쪽·먼 파티클 판단용 */
@Mixin(Particle.class)
public interface ParticleAccessor {
    @Accessor("posX")
    double damoon$x();

    @Accessor("posY")
    double damoon$y();

    @Accessor("posZ")
    double damoon$z();
}
//#endif
