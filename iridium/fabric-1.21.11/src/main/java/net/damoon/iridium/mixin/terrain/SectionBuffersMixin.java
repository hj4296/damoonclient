package net.damoon.iridium.mixin.terrain;

import net.damoon.iridium.terrain.FaceData;
import net.damoon.iridium.terrain.FaceHolder;
import net.minecraft.client.renderer.chunk.SectionBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SectionBuffers.class)
public abstract class SectionBuffersMixin implements FaceHolder {
    @Unique
    private volatile FaceData iridium$faces;

    @Override
    public FaceData iridium$faces() {
        return iridium$faces;
    }

    @Override
    public void iridium$setFaces(FaceData faces) {
        iridium$faces = faces;
    }
}
