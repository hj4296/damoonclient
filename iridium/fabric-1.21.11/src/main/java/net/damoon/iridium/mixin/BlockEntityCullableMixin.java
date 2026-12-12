package net.damoon.iridium.mixin;

import net.damoon.iridium.cull.Cullable;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockEntity.class)
public abstract class BlockEntityCullableMixin implements Cullable {
    @Unique
    private volatile boolean iridium$hidden;
    @Unique
    private volatile int iridium$cullTick;

    @Override
    public boolean iridium$hidden() {
        return iridium$hidden;
    }

    @Override
    public int iridium$cullTick() {
        return iridium$cullTick;
    }

    @Override
    public void iridium$setCull(boolean hidden, int tick) {
        iridium$cullTick = tick;
        iridium$hidden = hidden;
    }
}
