package net.damoon.core.mixin;

import net.damoon.core.Culling;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 다문 최적화: 안 그리는 몹·아이템은 화면 쪽(클라이언트) 틱을 쉼. 서버 쪽 월드는 건드리지 않음 */
@Mixin(World.class)
public abstract class WorldMixin {
    @Shadow
    @Final
    public boolean isRemote;

    @Redirect(method = "updateEntityWithOptionalForce", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;onUpdate()V"))
    private void damoon$tick(Entity e) {
        if (isRemote && Culling.skipTick(e)) return;
        e.onUpdate();
    }
}
