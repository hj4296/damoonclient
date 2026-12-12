package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Platform;
import net.damoon.core.common.ui.Ui;
import net.damoon.core.screen.DamoonScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
//#if MC >= 1.19
import net.minecraft.client.OptionInstance;
//#endif
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.server.level.ParticleStatus;
//#if MC >= 1.16 && MC < 1.21.11
import net.minecraft.client.GraphicsStatus;
//#endif

import java.io.File;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 화면 전환·게임 설정 */
public final class PlatformImpl implements Platform {
    private static Minecraft mc() { return Minecraft.getInstance(); }

    @Override public File configDir() { return FabricLoader.getInstance().getConfigDir().toFile(); }

    @Override public String mcVersion() { return SharedConstants.getCurrentVersion().name(); }

    @Override
    public void log(String message, Throwable error) {
        if (error == null) DamoonCore.LOG.info(message);
        else DamoonCore.LOG.warn(message, error);
    }

    @Override public void open(Ui ui) { mc().setScreen(new DamoonScreen(ui)); }

    @Override public void setScreen(Object s) { mc().setScreen((Screen) s); }

    @Override public Object currentScreen() { return mc().screen; }

    @Override public void singleplayer(Object parent) { mc().setScreen(new SelectWorldScreen((Screen) parent)); }

    @Override public void multiplayer(Object parent) { mc().setScreen(new JoinMultiplayerScreen((Screen) parent)); }

    @Override public void options(Object parent) { mc().setScreen(new OptionsScreen((Screen) parent, mc().options)); }

    @Override public void quit() { mc().stop(); }

    @Override public boolean hasMod(String id) { return FabricLoader.getInstance().isModLoaded(id); }

    @Override
    public void reloadChunks() {
        Minecraft mc = mc();
        if (mc == null || mc.levelRenderer == null || mc.level == null) return;
        mc.execute(() -> {
//#if MC >= 26.2
            if (mc.levelExtractor != null && mc.level != null) mc.levelExtractor.allChanged();
//#else
            if (mc.levelRenderer != null && mc.level != null) mc.levelRenderer.allChanged();
//#endif
        });
    }

    @Override public boolean hasCapes() { return FabricLoader.getInstance().isModLoaded("allcapes"); }

    @Override
    public void capes(Object parent) {
        try {
            Screen s = (Screen) Class.forName("net.damoon.capes.AllCapes").getMethod("screen", Screen.class).invoke(null, parent);
            if (s != null) mc().setScreen(s);
        } catch (Throwable t) {
            DamoonCore.LOG.warn("망토 화면을 열지 못함", t);
        }
    }

    /* ---------- FPS 부스트 ---------- */

    @Override
    public void applyFpsBoost(boolean on) {
        Options o = mc().options;
        if (o == null) return;
        boolean changed = false;
//#if MC >= 1.19
        changed |= boost("clouds", on, opt(o.cloudStatus()), CloudStatus.OFF, CloudStatus::valueOf);
        changed |= boost("shadows", on, opt(o.entityShadows()), false, Boolean::valueOf);
        changed |= boost("particles", on, opt(o.particles()), ParticleStatus.MINIMAL, ParticleStatus::valueOf);
        changed |= boost("mipmap", on, opt(o.mipmapLevels()), 0, Integer::valueOf);
        changed |= boost("vsync", on, opt(o.enableVsync()), false, Boolean::valueOf);
        changed |= boost("unlimited", on, opt(o.framerateLimit()), 260, Integer::valueOf);
//#if MC < 1.21.11
        changed |= boost("fast", on, opt(o.graphicsMode()), GraphicsStatus.FAST, GraphicsStatus::valueOf);
//#else
        changed |= boost("fast", on, opt(o.cutoutLeaves()), false, Boolean::valueOf);
        changed |= boost("fast", on, opt(o.improvedTransparency()), false, Boolean::valueOf, "orig.fast2");
//#endif
        changed |= boost("biomeblend", on, opt(o.biomeBlendRadius()), 0, Integer::valueOf);
//#else
        // 1.19 전에는 설정이 그냥 값이라, 바꾼 뒤 게임에 직접 알려 줘야 하는 것들이 있음
        changed |= boost("clouds", on, opt(() -> o.renderClouds, v -> o.renderClouds = v), CloudStatus.OFF, CloudStatus::valueOf);
        changed |= boost("shadows", on, opt(() -> o.entityShadows, v -> o.entityShadows = v), false, Boolean::valueOf);
        changed |= boost("particles", on, opt(() -> o.particles, v -> o.particles = v), ParticleStatus.MINIMAL, ParticleStatus::valueOf);
        boolean mip = boost("mipmap", on, opt(() -> o.mipmapLevels, v -> o.mipmapLevels = v), 0, Integer::valueOf);
        boolean vsync = boost("vsync", on, opt(() -> o.enableVsync, v -> o.enableVsync = v), false, Boolean::valueOf);
        boolean limit = boost("unlimited", on, opt(() -> o.framerateLimit, v -> o.framerateLimit = v), 260, Integer::valueOf);
//#if MC >= 1.16
        boolean gfx = boost("fast", on, opt(() -> o.graphicsMode, v -> o.graphicsMode = v), GraphicsStatus.FAST, GraphicsStatus::valueOf);
//#else
        boolean gfx = boost("fast", on, opt(() -> o.fancyGraphics, v -> o.fancyGraphics = v), false, Boolean::valueOf);
//#endif
        boolean blend = boost("biomeblend", on, opt(() -> o.biomeBlendRadius, v -> o.biomeBlendRadius = v), 0, Integer::valueOf);
        changed |= mip | vsync | limit | gfx | blend;
        try {
            if (vsync) mc().getWindow().updateVsync(o.enableVsync);
            if (limit) mc().getWindow().setFramerateLimit(o.framerateLimit);
            if (mip) {
//#if MC >= 1.15
                mc().updateMaxMipLevel(o.mipmapLevels);
//#endif
                mc().delayTextureReload();
            }
            if ((gfx || blend) && mc().levelRenderer != null) mc().levelRenderer.allChanged();
        } catch (Throwable t) {
            DamoonCore.LOG.warn("FPS 부스트 설정 반영 실패", t);
        }
//#endif
        if (changed) o.save();
    }

    /** 게임 설정 하나 (1.19 부터는 OptionInstance, 그 전은 Options 의 필드) */
    private interface Opt<T> {
        T get();
        void set(T v);
    }

//#if MC >= 1.19
    private static <T> Opt<T> opt(OptionInstance<T> o) {
        return opt(o::get, o::set);
    }

//#endif
    private static <T> Opt<T> opt(Supplier<T> get, Consumer<T> set) {
        return new Opt<T>() {
            @Override public T get() { return get.get(); }
            @Override public void set(T v) { set.accept(v); }
        };
    }

    private static <T> boolean boost(String key, boolean on, Opt<T> opt, T value, Function<String, T> parse) {
        return boost(key, on, opt, value, parse, "orig." + key);
    }

    /** 켤 때는 원래 값을 기억해 두고 바꾸고, 끌 때는 기억해 둔 값으로 되돌림 */
    private static <T> boolean boost(String key, boolean on, Opt<T> opt, T value, Function<String, T> parse, String store) {
        boolean want = on && Cfg.flag("fpsboost", key);
        String saved = Cfg.raw(store);
        try {
            if (want) {
                if (saved == null) Cfg.raw(store, name(opt.get()));
                if (!opt.get().equals(value)) {
                    opt.set(value);
                    return true;
                }
            } else if (saved != null) {
                Cfg.raw(store, null);
                T old = parse.apply(saved);
                if (!opt.get().equals(old)) {
                    opt.set(old);
                    return true;
                }
            }
        } catch (Throwable t) {
            DamoonCore.LOG.warn("FPS 부스트 설정 {} 적용 실패", key, t);
        }
        return false;
    }

    private static String name(Object v) {
        return v instanceof Enum<?> ? ((Enum<?>) v).name() : String.valueOf(v);
    }
}
