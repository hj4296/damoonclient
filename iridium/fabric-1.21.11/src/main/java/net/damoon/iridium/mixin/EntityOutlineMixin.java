package net.damoon.iridium.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.damoon.iridium.render.OutlineTracker;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 발광 엔티티가 없을 때 바닐라가 매 프레임 하는 윤곽선 합성(화면 전체)을 건너뜀.
 * 윤곽선 타겟이 투명하게 지워진 뒤 아무것도 그려지지 않았을 때만 건너뛰므로 화면은 바닐라와 같음 ({@link OutlineTracker}).
 */
@Mixin(LevelRenderer.class)
public abstract class EntityOutlineMixin {
    @Shadow private RenderTarget entityOutlineTarget;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void iridium$trackOutline(CallbackInfo ci) {
        OutlineTracker.target = this.entityOutlineTarget;
    }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void iridium$skipEmptyOutline(CallbackInfo ci) {
        RenderTarget target = this.entityOutlineTarget;
        OutlineTracker.target = target;
        if (target == null || !OutlineTracker.active()) return;
        GpuTexture texture = target.getColorTexture();
        if (texture == null) return;
        if (texture != OutlineTracker.tracked) {
            // 새로 만든 타겟(창 크기 바뀜 등)은 아직 아무도 안 썼음: 투명하게 한 번 지워서 상태를 확실히 함
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, 0);
        }
        if (!OutlineTracker.dirty) {
            OutlineTracker.skipped++;
            ci.cancel();
        }
    }
}
