package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.damoon.core.OldAnim;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.7 애니메이션 (1인칭, 1.21.1) */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

    @Shadow
    protected abstract void applyItemArmAttackTransform(PoseStack pose, HumanoidArm arm, float swingProgress);

    /** 지금 그리는 손이 '1.7 칼 막기' 상태인지 (렌더 스레드 전용) */
    @Unique
    private boolean damoon$blocking;

    /** 1.7 휘두르기: 공격 후 아이템이 내려갔다 올라오는 쿨다운 모션 제거 */
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
    private float damoon$oldSwing(LocalPlayer player, float partialTick) {
        return Cfg.onAnd("oldanim", "swing") ? 1.0F : player.getAttackStrengthScale(partialTick);
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void damoon$checkBlocking(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
                                      ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        damoon$blocking = Cfg.onAnd("oldanim", "block") && hand == InteractionHand.MAIN_HAND && mc.screen == null
                && stack.is(ItemTags.SWORDS) && mc.options.keyUse.isDown() && !player.isUsingItem();
    }

    /** 막는 중 블록히트면 휘두를 때 팔을 옮기지 않음 (일반 아이템 휘두르기의 이동, translate 13번째) */
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 12,
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void damoon$blockHitMove(PoseStack pose, float x, float y, float z) {
        if (damoon$blocking && Cfg.flag("oldanim", "blockhit")) return;
        pose.translate(x, y, z);
    }

    /** 칼 휘두르기 회전. 막는 중이면 1.7처럼 막기 자세에서 칼이 '톡' 내려갔다 올라옴 (블록히트) */
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmAttackTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"))
    private void damoon$blockHitSwing(ItemInHandRenderer self, PoseStack pose, HumanoidArm arm, float swing) {
        if (!damoon$blocking || !Cfg.flag("oldanim", "blockhit")) {
            this.applyItemArmAttackTransform(pose, arm, swing);
            return;
        }
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float a = Mth.sin(swing * swing * (float) Math.PI);
        float b = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        pose.mulPose(Axis.YP.rotationDegrees(side * (45.0F + a * -20.0F)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * b * -20.0F));
        pose.mulPose(Axis.XP.rotationDegrees(b * -40.0F));
        pose.mulPose(Axis.YP.rotationDegrees(side * -45.0F));
    }

    /** 1.7 칼 막기 자세 (1.7/1.8 의 doBlockTransformations 와 같은 각도) */
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void damoon$swordBlock(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
                                   ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!damoon$blocking) return;
        int q = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(q * -0.14142136F, 0.08F, 0.14142136F);
        pose.mulPose(Axis.XP.rotationDegrees(-102.25F));
        pose.mulPose(Axis.YP.rotationDegrees(q * 13.365F));
        pose.mulPose(Axis.ZP.rotationDegrees(q * 78.05F));
    }

    /** 1.7 애니메이션: 먹는 중·마시는 중·활 당기는 중에도 휘두르는 회전 (1.7/1.8.9 처럼, 팔 위치를 잡은 바로 뒤) */
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"))
    private void damoon$usingSwing(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
                                   ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (swing <= 0.0F || !player.isUsingItem() || player.getUsedItemHand() != hand || player.getUseItemRemainingTicks() <= 0) return;
        if (!Cfg.onAnd("oldanim", "usingswing") || !OldAnim.swingsWhileUsing(stack)) return;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        this.applyItemArmAttackTransform(pose, arm, swing);
    }
}
