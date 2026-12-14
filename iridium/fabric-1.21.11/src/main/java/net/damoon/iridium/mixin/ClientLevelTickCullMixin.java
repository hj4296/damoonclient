package net.damoon.iridium.mixin;

import net.damoon.iridium.tick.TickCull;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 안 보이는 몹·가만히 있는 아이템은 틱을 가볍게 (TickCull 참고) */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTickCullMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true, require = 0)
    private void iridium$tickCull(Entity entity, CallbackInfo ci) {
        if (TickCull.active() && TickCull.tryLightTick(minecraft, entity)) ci.cancel();
    }
}
