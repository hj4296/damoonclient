package net.damoon.core.mixin;

import net.damoon.core.OldAnim;
import net.damoon.core.common.Cfg;
//#if MC < 1.15
import net.minecraft.client.renderer.entity.layers.AbstractArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#if MC < 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
//#else
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC < 1.21.2
//#if MC >= 1.16
import net.minecraft.client.renderer.RenderType;
//#endif
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
//#else
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
//#endif
//#if MC >= 1.16
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
//#else
import net.minecraft.client.renderer.entity.layers.AbstractArmorLayer;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif

//#if MC < 1.15
/** 1.7 애니메이션: 맞으면 갑옷도 빨갛게 — 이 버전은 갑옷 층에 "맞으면 빨갛게" 를 켜기만 하면 됨 */
@Mixin(AbstractArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {
    @Inject(method = "colorsOnDamage", at = @At("RETURN"), cancellable = true)
    private void damoon$hurtRed(CallbackInfoReturnable<Boolean> cir) {
        if (Cfg.onAnd("oldanim", "armorred")) cir.setReturnValue(true);
    }
}
//#else
//#if MC < 1.21.2
/**
 * 1.7 애니메이션: 맞으면 갑옷도 몸과 같이 빨갛게.
 * 갑옷 그리기 방식(armor_cutout_no_cull)은 빨간 덧칠을 아예 안 받아서, 맞은 동안에만
 * 몸과 같은 방식(entity_cutout_no_cull)으로 그리고 몸과 같은 빨간 덧칠을 줌.
 */
//#else
/** 1.7 애니메이션: 맞으면 갑옷도 빨갛게 — 지금 그리는 갑옷의 주인이 맞은 상태인지 알려 줌 (EquipmentLayerRendererMixin 이 씀) */
//#endif
//#if MC >= 1.16
@Mixin(HumanoidArmorLayer.class)
//#else
@Mixin(AbstractArmorLayer.class)
//#endif
public abstract class HumanoidArmorLayerMixin {
//#if MC < 1.21.2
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

//#if MC >= 1.16
    @Redirect(method = "renderModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderType;armorCutoutNoCull(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;"))
    private RenderType damoon$hurtType(ResourceLocation texture) {
        return OldAnim.armorRed ? RenderType.entityCutoutNoCull(texture) : RenderType.armorCutoutNoCull(texture);
    }
//#endif

//#if MC < 1.21
    @ModifyArg(method = "renderModel", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
//#else
    @ModifyArg(method = "renderModel", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/HumanoidModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
//#endif
    private int damoon$hurtOverlay(int overlay) {
        return OldAnim.armorRed ? OldAnim.RED_OVERLAY : overlay;
    }
//#else
//#if MC < 1.21.9
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("HEAD"))
    private void damoon$hurtStart(PoseStack pose, MultiBufferSource buffers, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
//#else
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("HEAD"))
    private void damoon$hurtStart(PoseStack pose, SubmitNodeCollector nodes, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
//#endif
        OldAnim.armorRed = state.hasRedOverlay && Cfg.onAnd("oldanim", "armorred");
    }

//#if MC < 1.21.9
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("RETURN"))
    private void damoon$hurtEnd(PoseStack pose, MultiBufferSource buffers, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
//#else
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("RETURN"))
    private void damoon$hurtEnd(PoseStack pose, SubmitNodeCollector nodes, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
//#endif
        OldAnim.armorRed = false;
    }
//#endif
}
//#endif
