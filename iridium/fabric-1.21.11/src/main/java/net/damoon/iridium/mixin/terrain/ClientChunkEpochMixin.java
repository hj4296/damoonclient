package net.damoon.iridium.mixin.terrain;

import net.damoon.iridium.terrain.OcclusionCuller;
import net.minecraft.client.multiplayer.ClientChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 청크가 들어오거나 빠질 때도 세대 번호를 올림 (꽉 찬 이웃 가리개가 청크 블록 데이터를 직접 보므로) */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkEpochMixin {
    @Inject(method = "drop", at = @At("HEAD"))
    private void iridium$dropEpoch(CallbackInfo ci) {
        OcclusionCuller.bumpEpoch();
    }

    @Inject(method = "replaceWithPacketData", at = @At("HEAD"))
    private void iridium$loadEpoch(CallbackInfoReturnable<?> cir) {
        OcclusionCuller.bumpEpoch();
    }
}
