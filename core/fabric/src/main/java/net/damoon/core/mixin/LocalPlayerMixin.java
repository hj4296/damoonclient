//#if MC >= 1.21.11
package net.damoon.core.mixin;

import net.damoon.core.OldSneak;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 1.7 웅크리기: 바라보는 블록·엔티티를 화면과 같은 눈높이에서 고름 (켰을 때만, 1.21.11 은 여기서 고름) */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private static Vec3 damoon$pickEye(Entity e, float partialTick) {
        return OldSneak.eyePosition(e, partialTick);
    }

    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private static HitResult damoon$pickBlock(Entity e, double range, float partialTick, boolean fluids) {
        return OldSneak.pick(e, range, partialTick, fluids);
    }
}
//#endif
