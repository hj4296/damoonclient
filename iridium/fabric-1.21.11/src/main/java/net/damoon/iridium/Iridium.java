package net.damoon.iridium;

import net.damoon.iridium.bench.Bench;
import net.damoon.iridium.cull.Occlusion;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.damoon.iridium.screen.IridiumScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Iridium implements ClientModInitializer {
    public static final String MOD_ID = "iridium";
    public static final Logger LOG = LoggerFactory.getLogger("Iridium");

    /** Dynamic FPS가 있으면 창 비활성 FPS 제한은 그쪽에 맡김 (둘이 겹치지 않게) */
    public static final boolean DYNAMIC_FPS_LOADED = FabricLoader.getInstance().isModLoaded("dynamic_fps");

    @Override
    public void onInitializeClient() {
        Bench.init(); // -Diridium.bench 일 때만 (Iridium을 꺼도 동작)
        if (IridiumMixinPlugin.OFF) {
            LOG.info("Iridium 꺼짐 (-Diridium.off=true): 아무것도 바꾸지 않습니다");
            return;
        }
        IridiumConfig.load();
        ClientTickEvents.END_CLIENT_TICK.register(Occlusion::tick);

        // 설정 화면(ESC → 설정) 왼쪽 위에 Iridium 버튼
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof OptionsScreen) {
                Button button = Button.builder(Component.translatable("iridium.button"), b -> client.setScreen(createScreen(screen)))
                        .bounds(6, 6, 72, 20)
                        .tooltip(Tooltip.create(Component.translatable("iridium.button.tooltip")))
                        .build();
                Screens.getButtons(screen).add(button);
            }
        });

        String version = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
        LOG.info("Iridium {} 로드 완료 (Dynamic FPS {})", version, DYNAMIC_FPS_LOADED ? "감지됨" : "없음");
    }

    /** 다른 모드(Damoon Core 메뉴 등)에서도 이 함수로 설정 화면을 엽니다 */
    public static Screen createScreen(Screen parent) {
        return new IridiumScreen(parent);
    }
}
