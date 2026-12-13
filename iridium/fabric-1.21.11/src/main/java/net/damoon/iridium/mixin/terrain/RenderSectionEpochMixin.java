package net.damoon.iridium.mixin.terrain;

import net.damoon.iridium.terrain.OcclusionCuller;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 조각의 위치·블록·메시가 바뀔 때마다 세대 번호를 올려서, 가림 계산을 지난 프레임 것으로 다시 쓰지 않게 함 */
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionEpochMixin {
    @Inject(method = {"setSectionNode", "reset", "setDirty", "setSectionMesh"}, at = @At("HEAD"))
    private void iridium$bumpEpoch(CallbackInfo ci) {
        OcclusionCuller.bumpEpoch();
    }
}
