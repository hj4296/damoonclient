package net.damoon.iridium.mixin.terrain;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.damoon.iridium.terrain.LeafCulling;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 바닐라 블록 그리기 경로의 나뭇잎 안쪽 면 건너뛰기 */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererLeafMixin {
    @ModifyReturnValue(method = "shouldRenderFace", at = @At("RETURN"))
    private static boolean iridium$leafCulling(boolean draw, BlockAndTintGetter level, BlockState state, boolean cull, Direction side, BlockPos neighborPos) {
        if (!draw || !cull) return draw;
        return !LeafCulling.cull(level, state, level.getBlockState(neighborPos), neighborPos, side);
    }
}
