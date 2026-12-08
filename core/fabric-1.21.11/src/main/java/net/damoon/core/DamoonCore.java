package net.damoon.core;

import com.mojang.blaze3d.platform.InputConstants;
import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Offline;
import net.damoon.core.common.hud.Hud;
import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.TitleUi;
import net.damoon.core.screen.DamoonScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DamoonCore implements ClientModInitializer {
    public static final String VERSION = Damoon.VERSION;
    public static final Logger LOG = LoggerFactory.getLogger("Damoon");

    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("damoon", "main"));
    public static KeyMapping zoomKey;
    public static KeyMapping menuKey;
    public static KeyMapping freelookKey;

    private static boolean boostApplied;
    private static boolean sprintHeld;
    private static Boolean prevToggleCrouch;

    @Override
    public void onInitializeClient() {
        Damoon.init(new PlatformImpl(), new GameImpl());
        zoomKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.damoon.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.damoon.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));
        freelookKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.damoon.freelook", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY));

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("damoon", "hud"),
                (g, delta) -> Hud.render(new DrawImpl(g), Damoon.game));
        ClientTickEvents.END_CLIENT_TICK.register(DamoonCore::tick);
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof PauseScreen) offlineLanButton(screen);
        });
        Bench.init();
    }

    /** 오프라인 계정: 일시정지 화면의 '랜에 공개' 버튼을 끔 */
    private static void offlineLanButton(net.minecraft.client.gui.screens.Screen screen) {
        if (!Offline.active()) return;
        for (AbstractWidget b : Screens.getButtons(screen)) {
            if (b.getMessage().getContents() instanceof TranslatableContents tc && "menu.shareToLan".equals(tc.getKey())) {
                b.active = false;
                b.setTooltip(Tooltip.create(Component.literal(Offline.LAN_BLOCKED)));
            }
        }
    }

    private static boolean offlineChecked;

    private static void tick(Minecraft mc) {
        if (!offlineChecked) {
            offlineChecked = true;
            Offline.detect(mc.getUser().getProfileId());
        }
        Damoon.tick();
        if (!boostApplied && mc.getOverlay() == null) {
            boostApplied = true;
            Damoon.platform.applyFpsBoost(Cfg.on("fpsboost"));
        }
        while (menuKey.consumeClick()) {
            if (mc.screen == null) Damoon.open(new MenuUi(), null);
        }
        Zoom.tick(mc);
        Fullbright.tick(mc);
        Freelook.tick(mc);
        Culling.tick(mc);
        Bench.tick(mc);

        // 항상 달리기
        boolean sprint = Cfg.on("togglesprint") && mc.player != null && mc.screen == null;
        if (sprint) {
            mc.options.keySprint.setDown(true);
            sprintHeld = true;
        } else if (sprintHeld) {
            sprintHeld = false;
            if (!Cfg.on("togglesprint")) mc.options.keySprint.setDown(false);
        }
        // 토글 웅크리기 (게임의 '웅크리기: 토글' 설정을 켜고 끔)
        boolean sneak = Cfg.on("togglesneak");
        var crouch = mc.options.toggleCrouch();
        if (sneak && prevToggleCrouch == null) {
            prevToggleCrouch = crouch.get();
            crouch.set(true);
        } else if (!sneak && prevToggleCrouch != null) {
            crouch.set(prevToggleCrouch);
            prevToggleCrouch = null;
        }

        // 기본 첫 화면을 다문 첫 화면으로
        if (Cfg.on("custommenu") && mc.screen instanceof TitleScreen) {
            Damoon.open(new TitleUi(), null);
        } else if (!Cfg.on("custommenu") && mc.screen instanceof DamoonScreen s && s.ui instanceof TitleUi) {
            mc.setScreen(new TitleScreen());
        }
    }
}
