package net.damoon.iridium.mixin.terrain;

import net.damoon.iridium.terrain.OccluderBoxes;
import net.damoon.iridium.terrain.OccluderHolder;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SectionCompiler.Results.class)
public abstract class SectionResultsMixin implements OccluderHolder {
    @Unique private int[] iridium$occluders = OccluderBoxes.NONE;

    @Override
    public int[] iridium$occluders() {
        return iridium$occluders;
    }

    @Override
    public void iridium$setOccluders(int[] boxes) {
        iridium$occluders = boxes;
    }

    @Unique private float[] iridium$layerBounds;

    @Override
    public float[] iridium$layerBounds() {
        return iridium$layerBounds;
    }

    @Override
    public void iridium$setLayerBounds(float[] bounds) {
        iridium$layerBounds = bounds;
    }
}
