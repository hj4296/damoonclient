package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.damoon.core.OldAnim;
import net.damoon.core.common.Cfg;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.7 애니메이션: 맞으면 갑옷도 몸과 같이 빨갛게.
 * 갑옷 그리기 방식(armor_cutout_no_cull)은 빨간 덧칠을 아예 안 받아서, 맞은 동안에만
 * 몸과 같은 방식(entity_cutout_no_cull)으로 그리고 몸과 같은 빨간 덧칠을 줌.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"))
    private void damoon$hurtStart(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity e,
                                  float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        OldAnim.armorRed = (e.hurtTime > 0 || e.deathTime > 0) && Cfg.onAnd("oldanim", "armorred");
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("RETURN"))
    private void damoon$hurtEnd(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity e,
                                float a, float b, float c, float d, float f, float g, CallbackInfo ci) {
        OldAnim.armorRed = false;
    }

    @Redirect(method = "renderModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderType;armorCutoutNoCull(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;"))
    private RenderType damoon$hurtType(ResourceLocation texture) {
        return OldAnim.armorRed ? RenderType.entityCutoutNoCull(texture) : RenderType.armorCutoutNoCull(texture);
    }

    @ModifyArg(method = "renderModel", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private int damoon$hurtOverlay(int overlay) {
        return OldAnim.armorRed ? OldAnim.RED_OVERLAY : overlay;
    }
}
