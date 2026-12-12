package net.damoon.iridium.mixin;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.Stats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 먼 표지판은 나무판만 그리고 글자(가장 비싼 부분)는 건너뜀. 망원경으로 볼 때는 그대로 보임 */
@Mixin(AbstractSignRenderer.class)
public abstract class AbstractSignRendererMixin {
    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
            at = @At("TAIL"))
    private void iridium$cullSignText(SignBlockEntity sign, SignRenderState state, float partialTick, Vec3 camera,
                                      ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling, CallbackInfo ci) {
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        if (!cfg.signTextCullingActive()) return;
        if (Vec3.atCenterOf(sign.getBlockPos()).closerThan(camera, cfg.signTextDistance)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.isScoping()) return;
        if (state.frontText != null || state.backText != null) Stats.signTexts++;
        state.frontText = null;
        state.backText = null;
    }
}
