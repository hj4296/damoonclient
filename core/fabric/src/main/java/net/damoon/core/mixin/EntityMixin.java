package net.damoon.core.mixin;

import net.damoon.core.EntityKind;
import net.damoon.core.Freelook;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 자유 시점 중에는 마우스로 몸을 돌리지 않고 카메라만 돌림. 그리기 최적화용 엔티티 종류를 틱마다 한 번만 계산해 둠 */
@Mixin(Entity.class)
public abstract class EntityMixin implements EntityKind {
    @Unique
    private int damoon$kind;
    @Unique
    private int damoon$kindTick = Integer.MIN_VALUE;

    @Override
    public int damoon$cachedKind(int tick) {
        return damoon$kindTick == tick ? damoon$kind : Integer.MIN_VALUE;
    }

    @Override
    public void damoon$storeKind(int tick, int kind) {
        damoon$kind = kind;
        damoon$kindTick = tick;
    }

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void damoon$freelook(double yRot, double xRot, CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && Freelook.turn(yRot, xRot)) ci.cancel();
    }
}
