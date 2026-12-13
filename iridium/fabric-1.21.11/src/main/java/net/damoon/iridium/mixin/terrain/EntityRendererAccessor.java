package net.damoon.iridium.mixin.terrain;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 가림 컬링에서 엔티티의 실제 그리기 범위(바닐라 시야 검사와 같은 상자)와 그림자 크기를 얻으려고 */
@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {
    @Invoker("getBoundingBoxForCulling")
    AABB iridium$cullBox(Entity entity);

    @Invoker("affectedByCulling")
    boolean iridium$affectedByCulling(Entity entity);

    @Accessor("shadowRadius")
    float iridium$shadowRadius();
}
