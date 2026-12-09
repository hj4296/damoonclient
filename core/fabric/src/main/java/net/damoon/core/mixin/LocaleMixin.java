//#if MC < 1.16
package net.damoon.core.mixin;

import net.damoon.core.Assets;
import net.minecraft.client.resources.language.Locale;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** 언어를 불러올 때 다문 번역(키 이름 등)이 없으면 jar 에서 읽어 채움 (1.16 전에는 Locale 이 번역을 가짐) */
@Mixin(Locale.class)
public abstract class LocaleMixin {
    @Shadow @Final protected Map<String, String> storage;

    @Inject(method = "loadFrom", at = @At("RETURN"))
    private void damoon$lang(CallbackInfo ci) {
        Map<String, String> merged = Assets.withOurs(storage);
        if (merged != storage) for (Map.Entry<String, String> e : merged.entrySet()) storage.putIfAbsent(e.getKey(), e.getValue());
    }
}
//#endif
