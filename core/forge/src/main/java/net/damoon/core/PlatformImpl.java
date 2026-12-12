package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Platform;
import net.damoon.core.common.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.settings.GameSettings;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.opengl.Display;

import java.io.File;

/** 화면 전환·게임 설정 (1.8.9) */
public final class PlatformImpl implements Platform {
    private final Minecraft mc = Minecraft.getMinecraft();

    @Override public File configDir() { return new File(mc.mcDataDir, "config"); }

    /** 실제로 돌고 있는 마인크래프트 버전 (한 파일을 1.12~1.12.2 처럼 여러 버전에 씀. 상수는 빌드할 때 박히므로 실행 중에 읽음) */
    private static String mcVer;

    @Override
    public String mcVersion() {
        if (mcVer == null) {
            try {
                mcVer = (String) Class.forName("net.minecraftforge.common.ForgeVersion").getField("mcVersion").get(null);
            } catch (Throwable t) {
                mcVer = net.minecraftforge.common.ForgeVersion.mcVersion;
            }
        }
        return mcVer;
    }

    @Override
    public void log(String message, Throwable error) {
        if (error == null) DamoonCore.LOG.info(message);
        else DamoonCore.LOG.warn(message, error);
    }

    @Override public void open(Ui ui) { mc.displayGuiScreen(new DamoonScreen(ui)); }

    @Override public void setScreen(Object s) { mc.displayGuiScreen((GuiScreen) s); }

    @Override public Object currentScreen() { return mc.currentScreen; }

    @Override public void singleplayer(Object parent) { mc.displayGuiScreen(new GuiSelectWorld((GuiScreen) parent)); }

    @Override public void multiplayer(Object parent) { mc.displayGuiScreen(new GuiMultiplayer((GuiScreen) parent)); }

    @Override public void options(Object parent) { mc.displayGuiScreen(new GuiOptions((GuiScreen) parent, mc.gameSettings)); }

    @Override public void quit() { mc.shutdown(); }

    @Override public boolean hasCapes() { return Loader.isModLoaded("allcapes"); }

    @Override
    public void capes(Object parent) {
        try {
            GuiScreen s = (GuiScreen) Class.forName("net.damoon.capes.AllCapes").getMethod("screen", GuiScreen.class).invoke(null, parent);
            if (s != null) mc.displayGuiScreen(s);
        } catch (Throwable t) {
            DamoonCore.LOG.warn("망토 화면을 열지 못함", t);
        }
    }

    /* ---------- FPS 부스트 ---------- */

    @Override
    public boolean hasMod(String id) {
        return net.minecraftforge.fml.common.Loader.isModLoaded(id);
    }

    @Override
    public void reloadChunks() {
        if (mc.renderGlobal != null && mc.theWorld != null) mc.renderGlobal.loadRenderers();
    }

    @Override
    public void applyFpsBoost(boolean on) {
        GameSettings o = mc.gameSettings;
        if (o == null) return;
        boolean reloadRenderers = false, changed = false;

        int v = boostInt("clouds", on, o.clouds, 0);
        if (v != o.clouds) { o.clouds = v; changed = true; }
        v = boostInt("particles", on, o.particleSetting, 2);
        if (v != o.particleSetting) { o.particleSetting = v; changed = true; }
        v = boostInt("unlimited", on, o.limitFramerate, 260);
        if (v != o.limitFramerate) { o.limitFramerate = v; changed = true; }
        boolean b = boostBool("shadows", on, o.entityShadows, false);
        if (b != o.entityShadows) { o.entityShadows = b; changed = true; }
        b = boostBool("vsync", on, o.enableVsync, false);
        if (b != o.enableVsync) {
            o.enableVsync = b;
            changed = true;
            try { Display.setVSyncEnabled(b); } catch (Throwable ignored) {}
        }
        b = boostBool("fast", on, o.fancyGraphics, false);
        if (b != o.fancyGraphics) { o.fancyGraphics = b; changed = reloadRenderers = true; }
        // 성능 측정 때는 VBO 를 그대로 둠: 그래픽 카드 없는 테스트 환경(소프트웨어 렌더링)에서는 진짜 그래픽 카드와 반대로 느려져서
        b = boostBool("vbo", on && !Boolean.getBoolean("damoon.bench"), o.useVbo, true);
        if (b != o.useVbo) { o.useVbo = b; changed = reloadRenderers = true; }
        v = boostInt("smooth", on, o.ambientOcclusion, 0);
        if (v != o.ambientOcclusion) { o.ambientOcclusion = v; changed = reloadRenderers = true; }
        v = boostInt("mipmap", on, o.mipmapLevels, 0);
        if (v != o.mipmapLevels) {
            o.mipmapLevels = v;
            changed = true;
            if (mc.getTextureMapBlocks() != null) {
                mc.getTextureMapBlocks().setMipmapLevels(v);
                mc.scheduleResourcesRefresh();
            }
        }
        if (reloadRenderers && mc.renderGlobal != null && mc.theWorld != null) mc.renderGlobal.loadRenderers();
        if (changed) o.saveOptions();
    }

    /** 켤 때는 원래 값을 기억하고 바꾼 값을, 끌 때는 기억해 둔 값을 돌려줌 */
    private static int boostInt(String key, boolean on, int current, int value) {
        String store = "orig." + key, saved = Cfg.raw(store);
        if (on && Cfg.flag("fpsboost", key)) {
            if (saved == null) Cfg.raw(store, String.valueOf(current));
            return value;
        }
        if (saved != null) {
            Cfg.raw(store, null);
            try {
                return Integer.parseInt(saved);
            } catch (NumberFormatException e) {
                return current;
            }
        }
        return current;
    }

    private static boolean boostBool(String key, boolean on, boolean current, boolean value) {
        String store = "orig." + key, saved = Cfg.raw(store);
        if (on && Cfg.flag("fpsboost", key)) {
            if (saved == null) Cfg.raw(store, String.valueOf(current));
            return value;
        }
        if (saved != null) {
            Cfg.raw(store, null);
            return Boolean.parseBoolean(saved);
        }
        return current;
    }
}
