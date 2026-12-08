package net.damoon.core.mixin;

import net.damoon.core.LightCache;

import net.minecraft.client.particle.Particle;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 빠른 그리기 엔진: 엔티티·파티클에 밝기 캐시 칸을 붙임 */
@Mixin({Entity.class, Particle.class})
public abstract class LightCacheMixin implements LightCache {
    @Unique
    private int damoon$lightValue, damoon$lightAt = Integer.MIN_VALUE;

    @Override
    public int damoon$light() {
        return damoon$lightValue;
    }

    @Override
    public int damoon$lightTick() {
        return damoon$lightAt;
    }

    @Override
    public void damoon$setLight(int light, int tick) {
        damoon$lightValue = light;
        damoon$lightAt = tick;
    }
}
