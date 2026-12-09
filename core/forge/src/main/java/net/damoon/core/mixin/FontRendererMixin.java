package net.damoon.core.mixin;

import net.damoon.core.FontBatch;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 빠른 그리기 엔진 - 글자 묶어 그리기 (FontBatch 참고). 글자 모양 계산은 원래 게임과 똑같이 */
@Mixin(FontRenderer.class)
public abstract class FontRendererMixin {
//#if MC >= 1.10
    @Shadow @Final protected int[] charWidth;
    @Shadow @Final protected byte[] glyphWidth;
//#else
    @Shadow protected int[] charWidth;
    @Shadow protected byte[] glyphWidth;
//#endif
    @Shadow @Final protected ResourceLocation locationFontTexture;
    @Shadow protected float posX;
    @Shadow protected float posY;
    @Shadow private boolean underlineStyle;
    @Shadow private boolean strikethroughStyle;

    /** 포지가 덧붙인 메서드라 난독화 이름이 없음 */
    @Shadow(remap = false) protected abstract void bindTexture(ResourceLocation location);

    @Shadow
    private ResourceLocation getUnicodePageLocation(int page) {
        throw new AssertionError();
    }

    @Inject(method = "renderStringAtPos", at = @At("HEAD"))
    private void damoon$batchBegin(String text, boolean shadow, CallbackInfo ci) {
        FontBatch.begin();
    }

    @Inject(method = "renderStringAtPos", at = @At("RETURN"))
    private void damoon$batchEnd(String text, boolean shadow, CallbackInfo ci) {
        FontBatch.end();
    }

    /** 밑줄·취소선은 글자 위에 그려야 하므로 그 전에 모아 둔 글자를 먼저 그림 */
    @Inject(method = "doDraw", at = @At("HEAD"), remap = false)
    private void damoon$batchLines(float width, CallbackInfo ci) {
        if (FontBatch.on() && (underlineStyle || strikethroughStyle)) FontBatch.flush();
    }

    @Inject(method = "setColor", at = @At("HEAD"), remap = false)
    private void damoon$batchColor(float r, float g, float b, float a, CallbackInfo ci) {
        FontBatch.color(r, g, b, a);
    }

    @Inject(method = "renderDefaultChar", at = @At("HEAD"), cancellable = true)
    private void damoon$defaultChar(int ch, boolean italic, CallbackInfoReturnable<Float> cir) {
        if (!FontBatch.on()) return;
        int i = ch % 16 * 8;
        int j = ch / 16 * 8;
        int k = italic ? 1 : 0;
        if (!FontBatch.sameTexture(locationFontTexture)) bindTexture(locationFontTexture);
        int l = charWidth[ch];
        float f = l - 0.01F;
        FontBatch.glyph(posX + k, posY, i / 128.0F, j / 128.0F,
                posX - k, posY + 7.99F, i / 128.0F, (j + 7.99F) / 128.0F,
                posX + f - 1.0F + k, posY, (i + f - 1.0F) / 128.0F, j / 128.0F,
                posX + f - 1.0F - k, posY + 7.99F, (i + f - 1.0F) / 128.0F, (j + 7.99F) / 128.0F);
        cir.setReturnValue((float) l);
    }

    @Inject(method = "renderUnicodeChar", at = @At("HEAD"), cancellable = true)
    private void damoon$unicodeChar(char ch, boolean italic, CallbackInfoReturnable<Float> cir) {
        if (!FontBatch.on()) return;
        if (glyphWidth[ch] == 0) {
            cir.setReturnValue(0.0F);
            return;
        }
        ResourceLocation page = getUnicodePageLocation(ch / 256);
        if (!FontBatch.sameTexture(page)) bindTexture(page);
        int j = glyphWidth[ch] >>> 4;
        int k = glyphWidth[ch] & 15;
        float f = j;
        float f1 = k + 1;
        float f2 = ch % 16 * 16 + f;
        float f3 = (ch & 255) / 16 * 16;
        float f4 = f1 - f - 0.02F;
        float f5 = italic ? 1.0F : 0.0F;
        FontBatch.glyph(posX + f5, posY, f2 / 256.0F, f3 / 256.0F,
                posX - f5, posY + 7.99F, f2 / 256.0F, (f3 + 15.98F) / 256.0F,
                posX + f4 / 2.0F + f5, posY, (f2 + f4) / 256.0F, f3 / 256.0F,
                posX + f4 / 2.0F - f5, posY + 7.99F, (f2 + f4) / 256.0F, (f3 + 15.98F) / 256.0F);
        cir.setReturnValue((f1 - f) / 2.0F + 1.0F);
    }
}
