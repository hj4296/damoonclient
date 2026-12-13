package net.damoon.iridium.mixin;

import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.opengl.GlStateManager;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.render.ShaderPatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 셰이더 글을 GL 에 넘기기 직전에 같은 결과의 빠른 식으로 바꿈 (ShaderPatch) */
@Mixin(GlDevice.class)
public abstract class GlDeviceShaderMixin {
    @ModifyArg(method = "compileShader",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/opengl/GlStateManager;glShaderSource(ILjava/lang/String;)V"),
            index = 1)
    private String iridium$patchShader(String source) {
        return IridiumConfig.INSTANCE.enabled ? ShaderPatch.patch(source) : source;
    }
}
