package net.damoon.iridium.mixin.tick;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.tick.LidIdle;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 클라이언트에서 상자·덫 상자·엔더 상자의 틱은 뚜껑 애니메이션뿐인데, 닫힌 채 가만히 있으면 아무것도 바뀌지 않음.
 * 그런데도 바닐라는 틱마다 상자마다 블록 상태를 읽고 맞는지 확인한 뒤 부름 → 닫혀 있고 열릴 참도 아닌 상자는 그 과정을 통째로 건너뜀 (결과 같음).
 * 열리기 시작하면(서버가 보낸 열림 신호) 바로 원래대로 돎.
 */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BoundTickingBlockEntityMixin {
    @Shadow @Final private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
    private void iridium$skipIdleLid(CallbackInfo ci) {
        BlockEntity be = blockEntity;
        Class<?> c = be.getClass();
        ChestLidController lid;
        // 바닐라 상자 종류만 (다른 모드가 물려받아 만든 상자는 틱에서 다른 일을 할 수 있음)
        if (c == ChestBlockEntity.class || c == TrappedChestBlockEntity.class) lid = ((ChestBlockEntityAccessor) be).iridium$lid();
        else if (c == EnderChestBlockEntity.class) lid = ((EnderChestBlockEntityAccessor) be).iridium$lid();
        else return;
        Level level = be.getLevel();
        if (level != null && level.isClientSide() && ((LidIdle) lid).iridium$idle() && IridiumConfig.INSTANCE.entityTickFastActive()) ci.cancel();
    }
}
