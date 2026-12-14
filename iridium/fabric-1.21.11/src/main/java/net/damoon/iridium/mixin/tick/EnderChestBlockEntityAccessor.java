package net.damoon.iridium.mixin.tick;

import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EnderChestBlockEntity.class)
public interface EnderChestBlockEntityAccessor {
    @Accessor("chestLidController")
    ChestLidController iridium$lid();
}
