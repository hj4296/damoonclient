package net.damoon.iridium.mixin.terrain;

import com.mojang.blaze3d.vertex.MeshData;
import net.damoon.iridium.terrain.FaceData;
import net.damoon.iridium.terrain.FaceHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MeshData.class)
public abstract class MeshDataMixin implements FaceHolder {
    @Unique
    private FaceData iridium$faces;

    @Override
    public FaceData iridium$faces() {
        return iridium$faces;
    }

    @Override
    public void iridium$setFaces(FaceData faces) {
        iridium$faces = faces;
    }
}
