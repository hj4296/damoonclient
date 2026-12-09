package net.damoon.core.mixin;

import net.damoon.core.DamoonCore;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 게임 틱 끝마다 다문 코어 처리 */
@Mixin(Minecraft.class)
public abstract class MinecraftTickMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void damoon$tick(CallbackInfo ci) {
        DamoonCore.tick((Minecraft) (Object) this);
    }
}
