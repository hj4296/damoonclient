package net.damoon.core.mixin;

import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 안 보이는 엔티티 쉬게 하기: 서버가 보낸 다음 위치 읽기 */
@Mixin(EntityLivingBase.class)
public interface LivingAccessor {
    @Accessor("newPosRotationIncrements")
    int damoon$getIncrements();

    @Accessor("newPosRotationIncrements")
    void damoon$setIncrements(int v);

    @Accessor("newPosX")
    double damoon$getNewX();

    @Accessor("newPosY")
    double damoon$getNewY();

    @Accessor("newPosZ")
    double damoon$getNewZ();

    @Accessor("newRotationYaw")
    double damoon$getNewYaw();

    @Accessor("newRotationPitch")
    double damoon$getNewPitch();
}
