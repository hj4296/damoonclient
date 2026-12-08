package net.damoon.core.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface ParticleAccessor {
    @Accessor("x")
    double damoon$x();

    @Accessor("y")
    double damoon$y();

    @Accessor("z")
    double damoon$z();
}
