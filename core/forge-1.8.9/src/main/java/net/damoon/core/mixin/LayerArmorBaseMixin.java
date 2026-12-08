package net.damoon.core.mixin;

import net.damoon.core.common.Cfg;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.7 애니메이션: 맞으면 갑옷도 같이 빨갛게 */
@Mixin(LayerArmorBase.class)
public abstract class LayerArmorBaseMixin {
    @Inject(method = "shouldCombineTextures", at = @At("HEAD"), cancellable = true)
    private void damoon$armorRed(CallbackInfoReturnable<Boolean> cir) {
        if (Cfg.onAnd("oldanim", "armorred")) cir.setReturnValue(true);
    }
}
