package net.damoon.core.mixin;

import net.damoon.core.common.Occlusion;
import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.tileentity.TileEntityEndPortal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 다문 최적화: 멀리 있는 상자·표지판·머리 등은 그리지 않음 */
@Mixin(TileEntityRendererDispatcher.class)
public abstract class TileEntityRendererDispatcherMixin {
//#if MC >= 1.12
    @Inject(method = "render(Lnet/minecraft/tileentity/TileEntity;FI)V", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "renderTileEntity", at = @At("HEAD"), cancellable = true)
//#endif
    private void damoon$distance(TileEntity te, float partialTicks, int destroyStage, CallbackInfo ci) {
        if (!Perf.blockEntities && !Perf.occludeBlockEntities || te instanceof TileEntityBeacon || te instanceof TileEntityEndPortal) return;
        double d2 = te.getDistanceSq(TileEntityRendererDispatcher.staticPlayerX, TileEntityRendererDispatcher.staticPlayerY,
                TileEntityRendererDispatcher.staticPlayerZ);
        if (Perf.cullBlockEntity(d2) || Perf.occludeBlockEntities && Occlusion.hidden(te)) ci.cancel();
    }
}
