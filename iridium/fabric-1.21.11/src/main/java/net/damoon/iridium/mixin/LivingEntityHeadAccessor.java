package net.damoon.iridium.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 서버가 보낸 머리 방향으로 아직 돌아가는 중인지 (안 보이는 몹 틱 줄이기가 봄) */
@Mixin(LivingEntity.class)
public interface LivingEntityHeadAccessor {
    @Accessor("lerpHeadSteps")
    int iridium$lerpHeadSteps();
}
