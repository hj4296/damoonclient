//#if MC >= 1.16
package net.damoon.core.mixin;

import net.damoon.core.Assets;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** 언어를 불러올 때 다문 번역(키 이름 등)이 없으면 jar 에서 읽어 채움 */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
    @Inject(method = "loadFrom", at = @At("RETURN"))
    private static void damoon$lang(CallbackInfoReturnable<ClientLanguage> cir) {
        ClientLanguageAccessor s = (ClientLanguageAccessor) cir.getReturnValue();
        Map<String, String> merged = Assets.withOurs(s.damoon$storage());
        if (merged != s.damoon$storage()) s.damoon$setStorage(merged);
    }
}
//#endif
