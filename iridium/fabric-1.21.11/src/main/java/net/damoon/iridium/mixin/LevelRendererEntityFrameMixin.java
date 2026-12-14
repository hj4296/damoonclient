package net.damoon.iridium.mixin;

import net.damoon.iridium.tick.TickCull;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 그릴 엔티티를 고르는 패스마다 번호를 올림 (안 보이는 엔티티 틱 줄이기가 "최근에 그렸는지"를 봄) */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererEntityFrameMixin {
    // 다른 모드가 이 메서드를 바꿔서 못 붙으면 번호가 0에 머물러 틱 줄이기가 저절로 꺼짐 (게임은 그대로 돎)
    @Inject(method = "extractVisibleEntities", at = @At("HEAD"), require = 0)
    private void iridium$entityFrame(CallbackInfo ci) {
        TickCull.frame++;
    }
}
