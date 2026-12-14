package net.damoon.iridium.mixin.tick;

import net.damoon.iridium.tick.LidIdle;
import net.minecraft.world.level.block.entity.ChestLidController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChestLidController.class)
public abstract class ChestLidControllerMixin implements LidIdle {
    @Shadow private boolean shouldBeOpen;
    @Shadow private float openness;
    @Shadow private float oOpenness;

    /** 닫혀 있고 열릴 참도 아니면 tickLid는 oOpenness = openness(둘 다 0)만 하므로 건너뛰어도 같음 */
    @Override
    public boolean iridium$idle() {
        return !shouldBeOpen && openness == 0.0F && oOpenness == 0.0F;
    }
}
