package net.damoon.core.common.ui;

import net.damoon.core.common.Draw;

/** 다문 스타일 그리기 도구: 둥근 상자, 그림자, 스위치, 슬라이더, 아이콘 */
public final class Paint {
    private Paint() {}

    /* ---------- 색 ---------- */

    public static int alpha(int c, float a) {
        int al = (int) (((c >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a)));
        return (al << 24) | (c & 0xFFFFFF);
    }

    public static int withAlpha(int c, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF);
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    /* ---------- 상자 ---------- */

    /** 모서리가 둥근 상자 (r = 반지름, GUI 단위) */
    public static void round(Draw d, int x, int y, int w, int h, int r, int c) {
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            d.rect(x, y, x + w, y + h, c);
            return;
        }
        d.rect(x, y + r, x + w, y + h - r, c);
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            d.rect(x + in, y + i, x + w - in, y + i + 1, c);
            d.rect(x + in, y + h - i - 1, x + w - in, y + h - i, c);
        }
    }

    /** 둥근 테두리 (1단위 두께) */
    public static void outline(Draw d, int x, int y, int w, int h, int r, int c) {
        if (w <= 2 || h <= 2) return;
        r = Math.min(r, Math.min(w, h) / 2);
        d.rect(x + r, y, x + w - r, y + 1, c);
        d.rect(x + r, y + h - 1, x + w - r, y + h, c);
        d.rect(x, y + r, x + 1, y + h - r, c);
        d.rect(x + w - 1, y + r, x + w, y + h - r, c);
        for (int i = 0; i < r; i++) {
            int in = inset(r, i), next = i + 1 < r ? inset(r, i + 1) : 0;
            int len = Math.max(1, in - next);
            d.rect(x + in, y + i, x + in + len, y + i + 1, c);
            d.rect(x + w - in - len, y + i, x + w - in, y + i + 1, c);
            d.rect(x + in, y + h - i - 1, x + in + len, y + h - i, c);
            d.rect(x + w - in - len, y + h - i - 1, x + w - in, y + h - i, c);
        }
    }

    private static int inset(int r, int row) {
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    /** 위아래 그라데이션 둥근 상자 */
    public static void roundGradient(Draw d, int x, int y, int w, int h, int r, int top, int bottom) {
        r = Math.min(r, Math.min(w, h) / 2);
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            d.rect(x + in, y + i, x + w - in, y + i + 1, mix(top, bottom, (float) i / h));
            d.rect(x + in, y + h - i - 1, x + w - in, y + h - i, mix(top, bottom, (float) (h - i - 1) / h));
        }
        d.gradient(x, y + r, x + w, y + h - r, mix(top, bottom, (float) r / h), mix(top, bottom, (float) (h - r) / h));
    }

    /** 부드러운 그림자 */
    public static void shadow(Draw d, int x, int y, int w, int h, int r, int size, int strength) {
        for (int i = size; i >= 1; i--) {
            int a = strength * (size - i + 1) / (size + 1) / size;
            round(d, x - i, y - i + 2, w + i * 2, h + i * 2, r + i, withAlpha(0, a));
        }
    }

    /* ---------- 글자 ---------- */

    public static void centered(Draw d, String s, int cx, int y, int c, boolean shadow) {
        d.text(s, cx - d.textWidth(s) / 2, y, c, shadow);
    }

    /** 너비를 넘으면 … 로 줄임 */
    public static String fit(Draw d, String s, int maxW) {
        if (d.textWidth(s) <= maxW) return s;
        String dots = "…";
        int dw = d.textWidth(dots);
        int end = s.length();
        while (end > 0 && d.textWidth(s.substring(0, end)) + dw > maxW) end--;
        return s.substring(0, end) + dots;
    }

    /** 크게 쓴 글자 */
    public static void big(Draw d, String s, int x, int y, float scale, int c, boolean shadow) {
        d.push();
        d.translate(x, y);
        d.scale(scale);
        d.text(s, 0, 0, c, shadow);
        d.pop();
    }

    /* ---------- 아이콘 ---------- */

    /** 픽셀 아이콘. px = 한 칸 크기 (보통 1) */
    public static void icon(Draw d, String[] icon, int x, int y, float px, int c) {
        if (icon == null) return;
        if (px != 1f) {
            d.push();
            d.translate(x, y);
            d.scale(px);
            icon(d, icon, 0, 0, 1f, c);
            d.pop();
            return;
        }
        for (int row = 0; row < icon.length; row++) {
            String line = icon[row];
            int start = -1;
            for (int col = 0; col <= line.length(); col++) {
                boolean on = col < line.length() && line.charAt(col) == '#';
                if (on && start < 0) start = col;
                if (!on && start >= 0) {
                    d.rect(x + start, y + row, x + col, y + row + 1, c);
                    start = -1;
                }
            }
        }
    }

    /** 색이 들어간 둥근 칸 안에 아이콘 (모드 카드용) */
    public static void iconTile(Draw d, String[] icon, int x, int y, int size, int color, boolean on) {
        round(d, x, y, size, size, Math.max(2, size / 5), alpha(color, on ? 0.30f : 0.12f));
        outline(d, x, y, size, size, Math.max(2, size / 5), alpha(color, on ? 0.55f : 0.20f));
        float px = size >= 26 ? 2f : 1f;
        int s = (int) (9 * px);
        icon(d, icon, x + (size - s) / 2, y + (size - s) / 2, px, on ? color : mix(color, 0xFF6B7385, 0.6f));
    }

    /* ---------- 위젯 ---------- */

    /** 켜기/끄기 스위치. t = 0(꺼짐) ~ 1(켜짐) 애니메이션 값 */
    public static void toggle(Draw d, int x, int y, int w, int h, float t, boolean hover) {
        int off = hover ? 0xFF454D60 : 0xFF363D4E;
        round(d, x, y, w, h, h / 2, mix(off, Theme.ACCENT, t));
        int k = h - 4;
        int kx = x + 2 + (int) ((w - k - 4) * t);
        round(d, kx, y + 2, k, k, k / 2, mix(hover ? 0xFFB4BCCC : 0xFF9AA2B4, 0xFFFFFFFF, t));
    }

    /** 슬라이더. t = 0~1 */
    public static void slider(Draw d, int x, int y, int w, float t, boolean hover) {
        int cy = y + 4;
        round(d, x, cy - 1, w, 3, 1, 0xFF2C3242);
        round(d, x, cy - 1, Math.max(3, (int) (w * t)), 3, 1, Theme.ACCENT);
        int kx = x + (int) (w * t) - 4;
        round(d, kx, cy - 4, 8, 9, 3, hover ? 0xFFFFFFFF : 0xFFE6E9F0);
        outline(d, kx, cy - 4, 8, 9, 3, 0x60000000);
    }

    /** 다문 스타일 버튼 */
    public static void button(Draw d, int x, int y, int w, int h, String label, String[] icon, float hover, boolean primary, boolean enabled) {
        int base = primary ? 0xFF2A2414 : 0xFF1C2130;
        int hi = primary ? 0xFF3A3018 : 0xFF283044;
        if (!enabled) base = hi = 0xFF181B24;
        round(d, x, y, w, h, 4, mix(base, hi, hover));
        int border = primary ? mix(alpha(Theme.ACCENT, 0.55f), Theme.ACCENT, hover)
                : mix(0x30FFFFFF, alpha(Theme.ACCENT, 0.85f), hover);
        if (!enabled) border = 0x18FFFFFF;
        outline(d, x, y, w, h, 4, border);
        int tc = enabled ? (primary ? Theme.ACCENT : mix(Theme.TEXT, 0xFFFFFFFF, hover)) : Theme.FAINT;
        int tw = d.textWidth(label) + (icon != null ? 13 : 0);
        int tx = x + (w - tw) / 2, ty = y + (h - 8) / 2;
        if (icon != null) {
            icon(d, icon, tx, ty - 1, 1f, enabled ? (primary ? Theme.ACCENT : mix(Theme.DIM, Theme.ACCENT, hover)) : Theme.FAINT);
            tx += 13;
        }
        d.text(label, tx, ty, tc, false);
    }

    public static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
