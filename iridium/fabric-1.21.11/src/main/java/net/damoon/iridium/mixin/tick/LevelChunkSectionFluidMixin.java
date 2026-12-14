package net.damoon.iridium.mixin.tick;

import net.damoon.iridium.tick.FluidCounted;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 구역마다 액체 블록 수를 들고 있음. 0 = 아직 안 셈, n = 액체 (n-1)개.
 * 처음 물어볼 때만 세고(서버 쪽 구역은 아무도 묻지 않아서 셀 일이 없음), 블록이 바뀌면 그 차이만 고침.
 * 구역 내용을 통째로 바꾸는 곳(패킷으로 읽기, 다시 세기)에서는 "안 셈"으로 돌려놓음.
 */
@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionFluidMixin implements FluidCounted {
    @Shadow @Final private PalettedContainer<BlockState> states;

    @Unique private int iridium$fluids;

    @Override
    public boolean iridium$hasFluid() {
        int n = iridium$fluids;
        if (n == 0) {
            int[] c = new int[1];
            if (states.maybeHas(s -> !s.getFluidState().isEmpty())) {
                states.count((s, k) -> {
                    if (!s.getFluidState().isEmpty()) c[0] += k;
                });
            }
            n = c[0] + 1;
            iridium$fluids = n;
        }
        return n > 1;
    }

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private void iridium$fluidDelta(int x, int y, int z, BlockState now, boolean lock, CallbackInfoReturnable<BlockState> cir) {
        int n = iridium$fluids;
        if (n == 0) return;
        BlockState old = cir.getReturnValue();
        if (old != null && !old.getFluidState().isEmpty()) n--;
        if (!now.getFluidState().isEmpty()) n++;
        // 셈이 어긋나면(있을 수 없지만) 다음에 다시 셈
        iridium$fluids = n >= 1 ? n : 0;
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void iridium$fluidReset(FriendlyByteBuf buf, CallbackInfo ci) {
        iridium$fluids = 0;
    }

    @Inject(method = "recalcBlockCounts", at = @At("TAIL"))
    private void iridium$fluidRecount(CallbackInfo ci) {
        iridium$fluids = 0;
    }
}
