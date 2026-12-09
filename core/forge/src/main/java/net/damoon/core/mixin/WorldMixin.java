package net.damoon.core.mixin;

//#if MC < 1.9
import java.util.Collections;
import java.util.List;
import net.damoon.core.common.Perf;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.util.AxisAlignedBB;
//#endif
import net.damoon.core.Culling;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 다문 최적화: 안 그리는 몹·아이템은 화면 쪽(클라이언트) 틱을 쉼. 서버 쪽 월드는 건드리지 않음 */
@Mixin(World.class)
public abstract class WorldMixin {
    @Shadow
    @Final
    public boolean isRemote;

//#if MC < 1.9
    /**
     * 화면 쪽 파티클·아이템·경험치는 블록하고만 부딪힘 계산 (1.9부터는 원래 게임도 파티클을 이렇게 함).
     * 다른 엔티티 목록을 찾는 일을 건너뛰어, 파티클·떨어진 아이템이 많을 때 틱이 훨씬 가벼워짐
     */
    @Redirect(method = "getCollidingBoundingBoxes", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getEntitiesWithinAABBExcludingEntity(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/AxisAlignedBB;)Ljava/util/List;"), require = 0)
    private List<Entity> damoon$blocksOnly(World w, Entity e, AxisAlignedBB box) {
        if (isRemote && Perf.fastRender && (e instanceof EntityFX || e instanceof EntityItem || e instanceof EntityXPOrb)) return Collections.emptyList();
        return w.getEntitiesWithinAABBExcludingEntity(e, box);
    }
//#endif

    @Redirect(method = "updateEntityWithOptionalForce", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;onUpdate()V"))
    private void damoon$tick(Entity e) {
        if (isRemote && Culling.skipTick(e)) return;
        e.onUpdate();
    }
}
