package net.damoon.capes;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.damoon.capes.core.Capes;
import net.damoon.capes.core.Platform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/** 모든 망토 (Fabric 1.21.11) */
public final class AllCapes implements ClientModInitializer, Platform {
    public static final Logger LOG = LoggerFactory.getLogger("AllCapes");
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("allcapes", "main"));
    private static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        Capes.init(this);
        openKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.allcapes.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (openKey.consumeClick()) {
                if (mc.screen == null) mc.setScreen(new CapeScreen(null));
            }
        });
        // 옵션 → 스킨 사용자 지정 화면 왼쪽 위에 "망토 고르기" 버튼
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof SkinCustomizationScreen) {
                Screens.getButtons(screen).add(Button.builder(Component.literal("✦ 망토 고르기"),
                        b -> mc.setScreen(new CapeScreen(screen))).bounds(6, 6, 96, 20).build());
            }
        });
    }

    /** 다른 모드(다문 코어 등)가 망토 화면을 열 때 사용 */
    public static Screen screen(Screen parent) {
        return new CapeScreen(parent);
    }

    public static Identifier textureId(String hash) {
        return Identifier.fromNamespaceAndPath("allcapes", "cape/" + hash);
    }

    /* ---------- Platform ---------- */

    @Override
    public File gameDir() {
        return FabricLoader.getInstance().getGameDir().toFile();
    }

    @Override
    public String userName() {
        return Minecraft.getInstance().getUser().getName();
    }

    @Override
    public String userUuid() {
        return Minecraft.getInstance().getUser().getProfileId().toString().replace("-", "");
    }

    @Override
    public void joinServer(String serverId) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        mc.services().sessionService().joinServer(mc.getUser().getProfileId(), mc.getUser().getAccessToken(), serverId);
    }

    @Override
    public void runOnMainThread(Runnable task) {
        Minecraft.getInstance().execute(task);
    }

    @Override
    public void registerTexture(String hash, byte[] png) throws Exception {
        NativeImage image = NativeImage.read(png);
        Minecraft.getInstance().getTextureManager().register(textureId(hash), new DynamicTexture(() -> "allcapes cape " + hash, image));
    }

    @Override
    public void log(String message, Throwable error) {
        if (error == null) LOG.info(message);
        else LOG.warn(message, error);
    }
}
