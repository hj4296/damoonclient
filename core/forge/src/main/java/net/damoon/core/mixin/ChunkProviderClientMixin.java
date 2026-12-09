//#if MC < 1.9
package net.damoon.core.mixin;

import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.util.LongHashMap;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 다문 최적화 (1.8.9): 화면 쪽 월드에서 블록 하나를 읽을 때마다 청크 표를 새로 뒤지지 않고,
 * 마지막으로 찾은 청크를 기억해 둠. 몹·아이템·파티클이 움직일 때 같은 청크를 수십 번씩 찾기 때문.
 * 청크 조각을 만드는 스레드도 읽으므로 한 칸짜리 volatile 로만 주고받음 (쓰기는 게임 스레드만)
 */
@Mixin(ChunkProviderClient.class)
public abstract class ChunkProviderClientMixin {
    @Unique
    private volatile Chunk damoon$last;
    /** 기억 칸은 게임 스레드(이 객체를 만든 스레드)에서만 바꿈. 다른 스레드는 읽기만 해서, 지운 청크가 다시 들어오는 일이 없게 */
    @Unique
    private final Thread damoon$owner = Thread.currentThread();

    @Redirect(method = "provideChunk(II)Lnet/minecraft/world/chunk/Chunk;", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/LongHashMap;getValueByKey(J)Ljava/lang/Object;"), require = 0)
    private Object damoon$cached(LongHashMap<Chunk> map, long key) {
        Chunk c = damoon$last;
        if (c != null && ((long) c.xPosition & 4294967295L | ((long) c.zPosition & 4294967295L) << 32) == key) return c;
        c = map.getValueByKey(key);
        if (c != null && Thread.currentThread() == damoon$owner) damoon$last = c;
        return c;
    }

    @Inject(method = "unloadChunk", at = @At("HEAD"))
    private void damoon$forgetOnUnload(int x, int z, CallbackInfo ci) {
        damoon$last = null;
    }

    @Inject(method = "loadChunk", at = @At("HEAD"))
    private void damoon$forgetOnLoad(int x, int z, CallbackInfoReturnable<Chunk> cir) {
        damoon$last = null;
    }
}
//#endif
