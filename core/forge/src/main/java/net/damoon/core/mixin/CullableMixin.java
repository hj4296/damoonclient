package net.damoon.core.mixin;

import net.damoon.core.common.Cullable;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 다문 최적화: 엔티티·블록 엔티티에 '가려짐' 표시를 붙임 */
@Mixin({Entity.class, TileEntity.class})
public abstract class CullableMixin implements Cullable {
    @Unique
    private volatile boolean damoon$hiddenFlag;

    @Override
    public boolean damoon$hidden() {
        return damoon$hiddenFlag;
    }

    @Override
    public void damoon$setHidden(boolean hidden) {
        damoon$hiddenFlag = hidden;
    }
}
