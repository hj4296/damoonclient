package net.damoon.core.common;

import net.damoon.core.common.ui.Icons;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 메뉴에 나오는 모드 하나 */
public final class Module {
    public enum Category {
        ALL("전체", 0xFFF3C969, Icons.GRID),
        HUD("화면 표시", 0xFF5AA9FF, Icons.MONITOR),
        COMBAT("전투", 0xFFFF6B6B, Icons.SWORD),
        VISUAL("화면 효과", 0xFFB98CFF, Icons.EYE),
        UTIL("편의", 0xFF4FD1A5, Icons.WRENCH),
        PERF("최적화", 0xFFFFB347, Icons.BOLT);

        public final String label;
        public final int color;
        public final String[] icon;

        Category(String label, int color, String[] icon) {
            this.label = label;
            this.color = color;
            this.icon = icon;
        }
    }

    public final String id, name, desc;
    public final Category category;
    public final String[] icon;
    public final boolean def;
    /** 화면에 그려지는 HUD 요소인지 (위치·크기를 옮길 수 있음) */
    public final boolean hud;
    private final List<Setting> settings = new ArrayList<Setting>();
    /** 메뉴에 "추천" 표시 */
    public boolean recommended;
    /** "1.8.9" / "!1.8.9" 처럼 버전 제한. null 이면 모든 버전 */
    public String only;
    /** 단축키 안내 (예: "C키") */
    public String keyHint;

    Module(String id, String name, String desc, Category category, String[] icon, boolean def, boolean hud) {
        this.id = id;
        this.name = name;
        this.desc = desc;
        this.category = category;
        this.icon = icon;
        this.def = def;
        this.hud = hud;
        if (hud) {
            settings.add(Setting.slider("scale", "크기", 0.5, 2.0, 0.1, 1.0, "%"));
            settings.add(Setting.bool("background", "배경 상자", true));
            settings.add(Setting.color("color", "글자 색", 0));
        }
    }

    Module add(Setting s) {
        settings.add(s);
        return this;
    }

    Module only(String v) {
        this.only = v;
        return this;
    }

    Module recommended() {
        this.recommended = true;
        return this;
    }

    Module key(String hint) {
        this.keyHint = hint;
        return this;
    }

    public boolean available() {
        return Modules.matches(only);
    }

    /** 이 버전에서 쓸 수 있는 설정만 */
    public List<Setting> settings() {
        List<Setting> out = new ArrayList<Setting>();
        for (Setting s : settings) if (s.available()) out.add(s);
        return Collections.unmodifiableList(out);
    }

    public Setting setting(String id) {
        for (Setting s : settings) if (s.id.equals(id)) return s;
        return null;
    }

    public boolean on() {
        return Cfg.on(id);
    }
}
