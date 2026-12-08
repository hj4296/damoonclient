package net.damoon.core.mixin;

import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 다문 최적화: 멀리 있는 몹·아이템·플레이어는 그리지 않음 */
@Mixin(RenderManager.class)
public abstract class RenderManagerMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void damoon$distance(Entity entity, ICamera camera, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (!Perf.entities) return;
        int kind = damoon$kind(entity);
        if (kind >= 0 && Perf.cullEntity(kind, entity.getDistanceSq(camX, camY, camZ))) cir.setReturnValue(false);
    }

    private static int damoon$kind(Entity e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e == mc.getRenderViewEntity()) return -1;
        if (mc.thePlayer != null && (e.riddenByEntity == mc.thePlayer || mc.thePlayer.ridingEntity == e)) return -1;
        if (e instanceof EntityPlayer) return 2;
        if (e instanceof EntityDragon || e instanceof EntityWither) return -1;
        if (e instanceof EntityLivingBase) return 0;
        if (e instanceof EntityItem || e instanceof EntityXPOrb || e instanceof EntityHanging) return 1;
        return -1;
    }
}
