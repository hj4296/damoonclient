//#if MC >= 1.16
package net.damoon.core.mixin;

import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ClientLanguage.class)
public interface ClientLanguageAccessor {
    @Accessor("storage")
    Map<String, String> damoon$storage();

    @Mutable
    @Accessor("storage")
    void damoon$setStorage(Map<String, String> storage);
}
//#endif
