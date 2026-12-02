package net.damoon.iridium.test.mixin;

import net.damoon.iridium.test.TestCounters;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererCountMixin {
    @Inject(method = "extractVisibleEntities", at = @At("TAIL"))
    private void iridiumTest$countEntities(Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState state, CallbackInfo ci) {
        TestCounters.entities = state.entityRenderStates.size();
    }

    @Inject(method = "extractVisibleBlockEntities", at = @At("TAIL"))
    private void iridiumTest$countBlockEntities(Camera camera, float partialTick, LevelRenderState state, CallbackInfo ci) {
        TestCounters.blockEntities = state.blockEntityRenderStates.size();
    }
}
