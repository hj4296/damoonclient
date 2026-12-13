package net.damoon.iridium.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.util.profiling.ContinuousProfiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 벤치마크용: 게임 자체 프로파일러 결과를 읽음 */
@Mixin(Minecraft.class)
public interface BenchProfilerAccessor {
    @Accessor("fpsPieProfiler")
    ContinuousProfiler iridium$fpsPieProfiler();
}
