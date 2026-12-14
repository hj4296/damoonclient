package net.damoon.iridium.mixin.tick;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.damoon.iridium.IridiumConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * 클라이언트에서 움직임이 0인 엔티티(떠 있는 아이템 등)가 틱마다 move를 부르면, 바닐라는 주변 엔티티 충돌 상자를 모두 찾은 뒤
 * 움직임이 0이라 그 목록을 쓰지 않고 버림. 움직임이 0일 때는 찾지 않음 (결과 같음).
 */
@Mixin(Entity.class)
public abstract class EntityCollideFastMixin {
    @WrapOperation(method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> iridium$skipWhenStill(Level level, Entity self, AABB box, Operation<List<VoxelShape>> original, @Local(argsOnly = true) Vec3 move) {
        if (move.lengthSqr() == 0.0 && level.isClientSide() && IridiumConfig.INSTANCE.entityTickFastActive()) return List.of();
        return original.call(level, self, box);
    }
}
