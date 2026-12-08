package net.damoon.core.common;

/** 모드 하나의 설정 항목 (켜기/끄기, 슬라이더, 고르기, 색) */
public final class Setting {
    public enum Type { BOOL, SLIDER, CHOICE, COLOR }

    /** 색 설정에서 고를 수 있는 색 (마지막은 무지개) */
    public static final int[] COLORS = {
            0xFFFFFFFF, 0xFFF3C969, 0xFF6EC8FF, 0xFF7CF29A, 0xFFFF6B6B, 0xFFB98CFF, 0xFFFF8FD0, 0
    };
    public static final String[] COLOR_NAMES = {"흰색", "금색", "하늘색", "초록", "빨강", "보라", "분홍", "무지개"};
    public static final int RAINBOW = 7;

    public final String id, name;
    public final Type type;
    public final double min, max, step, def;
    public final String[] choices;
    /** "1.8.9" 처럼 그 버전에서만, "!1.8.9" 처럼 그 버전만 빼고. null 이면 모든 버전 */
    public String only;
    /** 숫자 뒤에 붙는 단위 */
    public String unit = "";

    private Setting(String id, String name, Type type, double min, double max, double step, double def, String[] choices) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.min = min;
        this.max = max;
        this.step = step;
        this.def = def;
        this.choices = choices;
    }

    public static Setting bool(String id, String name, boolean def) {
        return new Setting(id, name, Type.BOOL, 0, 1, 1, def ? 1 : 0, null);
    }

    public static Setting slider(String id, String name, double min, double max, double step, double def, String unit) {
        Setting s = new Setting(id, name, Type.SLIDER, min, max, step, def, null);
        s.unit = unit;
        return s;
    }

    public static Setting choice(String id, String name, int def, String... choices) {
        return new Setting(id, name, Type.CHOICE, 0, choices.length - 1, 1, def, choices);
    }

    public static Setting color(String id, String name, int def) {
        return new Setting(id, name, Type.COLOR, 0, COLORS.length - 1, 1, def, COLOR_NAMES);
    }

    public Setting only(String v) {
        this.only = v;
        return this;
    }

    public boolean available() {
        return Modules.matches(only);
    }

    /** 슬라이더 값 표시 */
    public String format(double v) {
        if (step >= 1) return (int) Math.round(v) + unit;
        if ("%".equals(unit)) return (int) Math.round(v * 100) + "%";
        return String.format(java.util.Locale.ROOT, "%.1f", v) + unit;
    }

    /** 고른 색 (무지개면 시간·위치에 따라 바뀜) */
    public static int colorOf(int index, int offset) {
        if (index < 0 || index >= COLORS.length) index = 0;
        if (index == RAINBOW) return rainbow(offset);
        return COLORS[index];
    }

    public static int rainbow(int offset) {
        float h = ((System.currentTimeMillis() / 12 + offset * 3) % 360) / 360f;
        return 0xFF000000 | hsv(h, 0.55f, 1f);
    }

    static int hsv(float h, float s, float v) {
        float r, g, b;
        int i = (int) (h * 6) % 6;
        float f = h * 6 - (int) (h * 6), p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        switch (i) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q; break;
        }
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }
}
