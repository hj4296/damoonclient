//#if MC < 1.21.5
package net.damoon.core.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 안 보이는 엔티티 쉬게 하기: 서버가 보낸 다음 위치 읽기 */
@Mixin(LivingEntity.class)
public interface LivingAccessor {
    @Accessor("lerpSteps")
    int damoon$getLerpSteps();

    @Accessor("lerpSteps")
    void damoon$setLerpSteps(int v);

    @Accessor("lerpX")
    double damoon$getLerpX();

    @Accessor("lerpY")
    double damoon$getLerpY();

    @Accessor("lerpZ")
    double damoon$getLerpZ();

    @Accessor("lerpYRot")
    double damoon$getLerpYRot();

    @Accessor("lerpXRot")
    double damoon$getLerpXRot();
}
//#endif
