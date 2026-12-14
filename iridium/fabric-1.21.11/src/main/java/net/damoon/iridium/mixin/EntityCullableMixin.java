package net.damoon.iridium.mixin;

import net.damoon.iridium.cull.Cullable;
import net.damoon.iridium.cull.Drawn;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public abstract class EntityCullableMixin implements Cullable, Drawn {
    @Unique
    private volatile boolean iridium$hidden;
    @Unique
    private volatile int iridium$cullTick;
    @Unique
    private int iridium$drawnFrame = Integer.MIN_VALUE / 2;
    @Unique
    private byte iridium$tickType;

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

    @Override
    public int iridium$drawnFrame() {
        return iridium$drawnFrame;
    }

    @Override
    public void iridium$setDrawnFrame(int frame) {
        iridium$drawnFrame = frame;
    }

    @Override
    public byte iridium$tickType() {
        return iridium$tickType;
    }

    @Override
    public void iridium$setTickType(byte type) {
        iridium$tickType = type;
    }
}
