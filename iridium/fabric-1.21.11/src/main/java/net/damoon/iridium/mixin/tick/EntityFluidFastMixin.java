package net.damoon.iridium.mixin.tick;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.tick.FluidCounted;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 클라이언트에서 몹·아이템이 틱마다 하는 "물·용암에 잠겼나" 계산: 바닐라는 몸이 걸친 블록을 하나씩 읽음.
 * 걸친 구역들에 액체가 한 칸도 없으면 결과는 항상 "안 잠김"이므로, 바닐라가 하는 일(높이 0 기록, false)만 바로 함.
 * 액체가 있거나, 청크가 없거나, 플레이어(내 캐릭터 수영)면 바닐라 그대로.
 */
@Mixin(Entity.class)
public abstract class EntityFluidFastMixin {
    @Shadow protected Object2DoubleMap<TagKey<Fluid>> fluidHeight;

    @Shadow public abstract Level level();

    @Shadow public abstract AABB getBoundingBox();

    @Shadow public abstract boolean touchingUnloadedChunk();

    @Inject(method = "updateFluidHeightAndDoFluidPushing", at = @At("HEAD"), cancellable = true)
    private void iridium$dryFast(TagKey<Fluid> tag, double push, CallbackInfoReturnable<Boolean> cir) {
        Level lvl = level();
        if (!lvl.isClientSide() || !IridiumConfig.INSTANCE.entityTickFastActive() || (Object) this instanceof Player) return;
        AABB b = getBoundingBox().deflate(0.001);
        int x0 = Mth.floor(b.minX), x1 = Mth.ceil(b.maxX) - 1;
        int y0 = Mth.floor(b.minY), y1 = Mth.ceil(b.maxY) - 1;
        int z0 = Mth.floor(b.minZ), z1 = Mth.ceil(b.maxZ) - 1;
        if (x1 < x0 || y1 < y0 || z1 < z0) return;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk ch = lvl.getChunkSource().getChunk(cx, cz, false);
                if (ch == null) return;
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    int i = ch.getSectionIndexFromSectionY(sy);
                    // 높이 밖은 바닐라도 "액체 없음"
                    if (i < 0 || i >= ch.getSectionsCount()) continue;
                    if (((FluidCounted) ch.getSection(i)).iridium$hasFluid()) return;
                }
            }
        }
        // 바닐라는 이걸 먼저 보고 아무것도 기록하지 않고 false → 그 경우는 바닐라에 맡김
        if (touchingUnloadedChunk()) return;
        fluidHeight.put(tag, 0.0);
        cir.setReturnValue(false);
    }
}
