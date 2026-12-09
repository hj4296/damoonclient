//#if MC >= 1.15
package net.damoon.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.damoon.core.OldAnim;
import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
//#if MC >= 26.3
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
//#endif
//#if MC < 1.21.9
import net.minecraft.client.renderer.MultiBufferSource;
//#else
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC >= 1.19.4
import net.minecraft.tags.ItemTags;
//#endif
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

/** 1.7 애니메이션 (1인칭) */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

//#if MC >= 26.4
    @Shadow
    protected abstract void swingArmWithItem(float swingProgress, PoseStack poseStack, int side, HumanoidArm arm);
//#elseif MC >= 1.21.11
    @Shadow
    protected abstract void swingArm(float swingProgress, PoseStack poseStack, int side, HumanoidArm arm);
//#elseif MC >= 1.21.4
    @Shadow
    protected abstract void swingArm(float swingProgress, float equipProgress, PoseStack poseStack, int side, HumanoidArm arm);

    @Shadow
    protected abstract void applyItemArmTransform(PoseStack pose, HumanoidArm arm, float equipProgress);
//#endif

    @Shadow
    protected abstract void applyItemArmAttackTransform(PoseStack pose, HumanoidArm arm, float swingProgress);

    /** 지금 그리는 손이 '1.7 칼 막기' 상태인지 (렌더 스레드 전용) */
    @Unique
    private boolean damoon$blocking;

//#if MC < 26.3
    /** 1.7 휘두르기: 공격 후 아이템이 내려갔다 올라오는 쿨다운 모션 제거 (26.3부터는 FirstPersonHandsAndItemsMixin) */
    @Redirect(method = "tick", at = @At(value = "INVOKE",
//#if MC < 1.21.11
            target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
//#else
            target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"))
//#endif
    private float damoon$oldSwing(LocalPlayer player, float partialTick) {
//#if MC < 1.21.11
        return Cfg.onAnd("oldanim", "swing") ? 1.0F : player.getAttackStrengthScale(partialTick);
//#else
        return Cfg.onAnd("oldanim", "swing") ? 1.0F : player.getItemSwapScale(partialTick);
//#endif
    }
//#endif

    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
//#if MC >= 26.3
    private void damoon$checkBlocking(PlayerRenderState state, FirstPersonHandsAndItemsRenderState hands, float partialTick, float pitch, InteractionHand hand, float swing,
//#else
    private void damoon$checkBlocking(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
//#endif
//#if MC < 1.21.9
                                      ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
//#else
                                      ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
//#endif
//#if MC >= 26.3
        AbstractClientPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
//#endif
        net.damoon.core.Smoke.hand++;
        Minecraft mc = Minecraft.getInstance();
        damoon$blocking = Cfg.onAnd("oldanim", "block") && hand == InteractionHand.MAIN_HAND && mc.screen == null
//#if MC >= 1.19.4
                && stack.is(ItemTags.SWORDS) && mc.options.keyUse.isDown() && !player.isUsingItem();
//#else
                && stack.getItem() instanceof net.minecraft.world.item.SwordItem && mc.options.keyUse.isDown() && !player.isUsingItem();
//#endif
    }

//#if MC < 1.21.4
    /** 막는 중 블록히트면 휘두를 때 팔을 옮기지 않음 (일반 아이템 휘두르기의 이동, translate 13번째) */
//#if MC >= 1.19.3
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 12,
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void damoon$blockHitMove(PoseStack pose, float x, float y, float z) {
//#else
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 12,
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V"))
    private void damoon$blockHitMove(PoseStack pose, double x, double y, double z) {
//#endif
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
//#elseif MC < 1.21.11
    /**
     * 칼 휘두르기(WHACK) 모션 = 이동 + 팔 위치 + 회전. 막는 중이면 1.7처럼 이동 없이 팔 위치와 회전만 해서
     * 막기 자세 그대로 칼이 '톡' 내려갔다 올라오게 함 (블록히트). ordinal 2 = 세 번째 swingArm 호출
     */
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 2,
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;swingArm(FFLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
    private void damoon$blockHitSwing(ItemInHandRenderer self, float swing, float equip, PoseStack pose, int side, HumanoidArm arm) {
        if (!damoon$blocking || !Cfg.flag("oldanim", "blockhit")) {
            this.swingArm(swing, equip, pose, side, arm);
            return;
        }
        this.applyItemArmTransform(pose, arm, equip);
//#elseif MC >= 26.4
    /** 칼 휘두르기(WHACK) 모션 (26.4부터 휘두르기 종류별 함수 안에서 부름). 막는 중이면 회전만 (블록히트) */
    @Redirect(method = "applyItemSwingAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;swingArmWithItem(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
    private void damoon$blockHitSwing(ItemInHandRenderer self, float swing, PoseStack pose, int side, HumanoidArm arm) {
        if (!damoon$blocking || !Cfg.flag("oldanim", "blockhit")) {
            this.swingArmWithItem(swing, pose, side, arm);
            return;
        }
//#else
    /**
     * 칼 휘두르기(WHACK) 모션. 막는 중이면 1.7처럼 팔을 옮기지 않고 회전만 해서
     * 막기 자세 그대로 칼이 '톡' 내려갔다 올라오게 함 (블록히트).
     * ordinal 2 = renderArmWithItem 안의 세 번째 swingArm 호출 (일반 아이템 휘두르기)
     */
    @Redirect(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 2,
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V"))
    private void damoon$blockHitSwing(ItemInHandRenderer self, float swing, PoseStack pose, int side, HumanoidArm arm) {
        if (!damoon$blocking || !Cfg.flag("oldanim", "blockhit")) {
            this.swingArm(swing, pose, side, arm);
            return;
        }
//#endif
        float a = Mth.sin(swing * swing * (float) Math.PI);
        float b = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        pose.mulPose(Axis.YP.rotationDegrees(side * (45.0F + a * -20.0F)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * b * -20.0F));
        pose.mulPose(Axis.XP.rotationDegrees(b * -40.0F));
        pose.mulPose(Axis.YP.rotationDegrees(side * -45.0F));
    }

    /** 1.7 칼 막기 자세 (1.7/1.8 의 doBlockTransformations 와 같은 각도) */
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 1,
//#if MC < 1.21.5
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
//#elseif MC < 1.21.9
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
//#elseif MC < 26.3
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
//#else
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
//#endif
//#if MC >= 26.3
    private void damoon$swordBlock(PlayerRenderState state, FirstPersonHandsAndItemsRenderState hands, float partialTick, float pitch, InteractionHand hand, float swing,
//#else
    private void damoon$swordBlock(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
//#endif
//#if MC < 1.21.9
                                   ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
//#else
                                   ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
//#endif
//#if MC >= 26.3
        AbstractClientPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
//#endif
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
//#if MC >= 26.3
    private void damoon$usingSwing(PlayerRenderState state, FirstPersonHandsAndItemsRenderState hands, float partialTick, float pitch, InteractionHand hand, float swing,
//#else
    private void damoon$usingSwing(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swing,
//#endif
//#if MC < 1.21.9
                                   ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
//#else
                                   ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector buffers, int light, CallbackInfo ci) {
//#endif
//#if MC >= 26.3
        AbstractClientPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
//#endif
        if (swing <= 0.0F || !player.isUsingItem() || player.getUsedItemHand() != hand || player.getUseItemRemainingTicks() <= 0) return;
        if (!Cfg.onAnd("oldanim", "usingswing") || !OldAnim.swingsWhileUsing(stack)) return;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        this.applyItemArmAttackTransform(pose, arm, swing);
    }
}
//#endif
