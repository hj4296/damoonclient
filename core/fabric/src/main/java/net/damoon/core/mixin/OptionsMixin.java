package net.damoon.core.mixin;

import net.damoon.core.DamoonCore;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 다문 키(줌·메뉴·자유 시점)를 게임 키 목록에 넣음 → 조작 설정에서 바꿀 수 있고 options.txt 에 저장됨 */
@Mixin(Options.class)
public abstract class OptionsMixin {
    @Mutable @Shadow @Final public KeyMapping[] keyMappings;

    @Inject(method = "load()V", at = @At("HEAD"))
    private void damoon$keys(CallbackInfo ci) {
        keyMappings = DamoonCore.addKeys(keyMappings);
    }
}
