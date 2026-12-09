package net.damoon.core;

import com.mojang.blaze3d.platform.InputConstants;
import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Offline;
import net.damoon.core.common.hud.Hud;
import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.TitleUi;
import net.damoon.core.mixin.KeyMappingAccessor;
import net.damoon.core.screen.DamoonScreen;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
//#if MC >= 1.19.3
import net.minecraft.client.gui.components.Tooltip;
//#endif
//#if MC >= 1.16
import net.minecraft.network.chat.Component;
//#endif
//#if MC >= 1.19
import net.minecraft.network.chat.contents.TranslatableContents;
//#elseif MC >= 1.16
import net.minecraft.network.chat.TranslatableComponent;
//#else
import net.minecraft.client.resources.language.I18n;
//#endif
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
//#if MC >= 1.18
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//#else
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
//#endif

import java.util.Arrays;
import java.util.Map;

/**
 * 다문 코어 시작점 (Fabric). Fabric API 없이 믹스인만으로 연결해서 모든 버전에서 같은 방식으로 동작함:
 * 틱(Minecraft.tick 끝) · HUD(Gui.render 끝) · 키(Options.load 직전) · 일시정지 화면(PauseScreen.init 끝)
 */
public final class DamoonCore implements ClientModInitializer {
    public static final String VERSION = Damoon.VERSION;
//#if MC >= 1.18
    public static final Logger LOG = LoggerFactory.getLogger("Damoon");
//#else
    public static final Logger LOG = LogManager.getLogger("Damoon");
//#endif

//#if MC >= 1.21.9
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("damoon", "main"));
//#else
    public static final String CATEGORY = "key.categories.damoon";
//#endif
    public static KeyMapping zoomKey;
    public static KeyMapping menuKey;
    public static KeyMapping freelookKey;
    private static KeyMapping[] keys = new KeyMapping[0];

    private static boolean boostApplied;
    private static boolean sprintHeld;
    private static Boolean prevToggleCrouch;

    @Override
    public void onInitializeClient() {
        Damoon.init(new PlatformImpl(), new GameImpl());
//#if MC < 1.21.9
        // 조작 설정 화면이 분류 순서를 찾다가 멈추지 않게 다문 분류를 맨 뒤에 넣음
        Map<String, Integer> order = KeyMappingAccessor.damoon$categoryOrder();
        if (!order.containsKey(CATEGORY)) order.put(CATEGORY, order.values().stream().max(Integer::compare).orElse(0) + 1);
//#endif
        zoomKey = key("key.damoon.zoom", GLFW.GLFW_KEY_C);
        menuKey = key("key.damoon.menu", GLFW.GLFW_KEY_RIGHT_SHIFT);
        freelookKey = key("key.damoon.freelook", GLFW.GLFW_KEY_LEFT_ALT);
        keys = new KeyMapping[]{zoomKey, menuKey, freelookKey};
        Bench.init();
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    /** Options.load 직전: 게임 키 목록 뒤에 다문 키를 붙임 (이미 있으면 그대로) */
    public static KeyMapping[] addKeys(KeyMapping[] all) {
        if (keys.length == 0 || Arrays.asList(all).contains(keys[0])) return all;
        KeyMapping[] out = Arrays.copyOf(all, all.length + keys.length);
        System.arraycopy(keys, 0, out, all.length, keys.length);
        return out;
    }

    /** Gui.render 끝: 다문 HUD */
    public static void hud(DrawImpl draw) {
        Smoke.hud++;
        Hud.render(draw, Damoon.game);
    }

    /** 오프라인 계정: 일시정지 화면의 '랜에 공개' 버튼을 끔 */
    public static void pauseScreen(Screen screen) {
        if (!Offline.active()) return;
        for (GuiEventListener l : screen.children()) {
            if (!(l instanceof AbstractWidget)) continue;
            AbstractWidget b = (AbstractWidget) l;
            if (!isKey(b, "menu.shareToLan")) continue;
            b.active = false;
//#if MC >= 1.19.3
            b.setTooltip(Tooltip.create(Component.literal(Offline.LAN_BLOCKED)));
//#endif
        }
    }

    /** 버튼 글자가 이 번역 키로 만든 것인지 */
    public static boolean isKey(AbstractWidget b, String key) {
//#if MC >= 1.19
        Object c = b.getMessage().getContents();
        return c instanceof TranslatableContents && key.equals(((TranslatableContents) c).getKey());
//#elseif MC >= 1.16
        Component m = b.getMessage();
        return m instanceof TranslatableComponent && key.equals(((TranslatableComponent) m).getKey());
//#else
        return I18n.get(key).equals(b.getMessage());
//#endif
    }

    private static boolean offlineChecked;

    /** Minecraft.tick 끝 */
    public static void tick(Minecraft mc) {
        if (!offlineChecked) {
            offlineChecked = true;
            Offline.detect(GameImpl.selfId(mc));
        }
        Damoon.tick();
        Smoke.tick(mc);
        if (!boostApplied && mc.getOverlay() == null) {
            boostApplied = true;
            Damoon.platform.applyFpsBoost(Cfg.on("fpsboost"));
        }
        if (menuKey == null) return;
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
            GameImpl.setDown(mc.options.keySprint, true);
            sprintHeld = true;
        } else if (sprintHeld) {
            sprintHeld = false;
            if (!Cfg.on("togglesprint")) GameImpl.setDown(mc.options.keySprint, false);
        }
        // 토글 웅크리기 (게임의 '웅크리기: 토글' 설정을 켜고 끔)
        boolean sneak = Cfg.on("togglesneak");
        if (sneak && prevToggleCrouch == null) {
            prevToggleCrouch = GameImpl.toggleCrouch(mc);
            GameImpl.toggleCrouch(mc, true);
        } else if (!sneak && prevToggleCrouch != null) {
            GameImpl.toggleCrouch(mc, prevToggleCrouch);
            prevToggleCrouch = null;
        }

        // 기본 첫 화면을 다문 첫 화면으로
        if (Cfg.on("custommenu") && mc.screen instanceof TitleScreen) {
            Damoon.open(new TitleUi(), null);
        } else if (!Cfg.on("custommenu") && mc.screen instanceof DamoonScreen && ((DamoonScreen) mc.screen).ui instanceof TitleUi) {
            mc.setScreen(new TitleScreen());
        }
    }
}
