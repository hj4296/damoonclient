package net.damoon.core.mixin;

import net.damoon.core.Culling;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 다문 최적화: 안 그리는 몹·아이템은 화면 쪽(클라이언트) 틱을 쉼. 서버 쪽 월드는 건드리지 않음 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Redirect(method = "tickNonPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;tick()V"))
    private void damoon$tick(Entity e) {
        if (Culling.skipTick(e)) return;
        e.tick();
    }
}
