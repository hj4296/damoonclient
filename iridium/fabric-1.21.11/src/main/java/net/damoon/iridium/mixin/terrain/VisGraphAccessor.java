package net.damoon.iridium.mixin.terrain;

import net.minecraft.client.renderer.chunk.VisGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.BitSet;

@Mixin(VisGraph.class)
public interface VisGraphAccessor {
    @Accessor("bitSet")
    BitSet iridium$bitSet();
}
