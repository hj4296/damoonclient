package net.damoon.core.common;

import net.damoon.core.common.ui.Ui;

/** 세 버전이 같이 쓰는 다문 코어의 중심 */
public final class Damoon {
    public static final String VERSION = "1.3.0";

    public static Platform platform;
    public static Game game;

    private Damoon() {}

    public static void init(Platform p, Game g) {
        platform = p;
        game = g;
        Cfg.load(p.configDir());
        Perf.update();
        log("다문 코어 " + VERSION + " 준비 (" + p.mcVersion() + ", 모드 " + Modules.all().size() + "개)", null);
    }

    /** 매 틱 끝 (게임 스레드) */
    public static void tick() {
        Cfg.tick();
        Perf.update();
        if (game == null) return;
        Stats.tick(game);
        Combat.tick(game);
    }

    /** 모드를 켜고 끌 때 */
    static void onToggle(String id, boolean on) {
        Perf.update();
        if ("fpsboost".equals(id) && platform != null) platform.applyFpsBoost(on);
    }

    /** 설정 값이 바뀔 때 */
    static void onSetting(String mod, String set) {
        Perf.update();
        if ("fpsboost".equals(mod) && platform != null && Cfg.on("fpsboost")) platform.applyFpsBoost(true);
    }

    public static void open(Ui ui, Object parent) {
        ui.parent = parent;
        platform.open(ui);
    }

    public static void log(String message, Throwable error) {
        if (platform != null) platform.log(message, error);
    }
}
