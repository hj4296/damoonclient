package net.damoon.core.mixin;

import net.damoon.core.EntityKind;
import net.damoon.core.Freelook;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 자유 시점 중에는 마우스로 몸을 돌리지 않고 카메라만 돌림. 가려진 것 숨기기 계산 결과도 엔티티에 기억해 둠 */
@Mixin(Entity.class)
public abstract class EntityMixin implements EntityKind {
    @Unique
    private int damoon$kind;
    @Unique
    private int damoon$kindTick = Integer.MIN_VALUE;
    @Unique
    private boolean damoon$named;
    @Unique
    private int damoon$namedTick = Integer.MIN_VALUE;

    @Override
    public int damoon$cachedKind(int tick) {
        return damoon$kindTick == tick ? damoon$kind : Integer.MIN_VALUE;
    }

    @Override
    public void damoon$storeKind(int tick, int kind) {
        damoon$kind = kind;
        damoon$kindTick = tick;
    }

    @Override
    public boolean damoon$named(int tick) {
        int age = tick - damoon$namedTick;
        if (age >= 20 || age < 0) {
            damoon$named = ((Entity) (Object) this).hasCustomName();
            // 처음 확인하는 틱을 엔티티마다 흩어 놓아, 한 틱에 몰리지 않게 함
            damoon$namedTick = damoon$namedTick == Integer.MIN_VALUE ? tick - (((Entity) (Object) this).getEntityId() & 15) : tick;
        }
        return damoon$named;
    }

//#if MC >= 1.10
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
//#else
    @Inject(method = "setAngles", at = @At("HEAD"), cancellable = true)
//#endif
    private void damoon$freelook(float yaw, float pitch, CallbackInfo ci) {
        if ((Object) this == Minecraft.getMinecraft().thePlayer && Freelook.turn(yaw, pitch)) ci.cancel();
    }
}
