package net.damoon.core.common.ui;

import net.damoon.core.common.Damoon;
import net.damoon.core.common.Draw;

/** 다문 첫 화면: 밤하늘, 별똥별, 언덕, 다문 로고와 버튼 */
public class TitleUi extends Ui {
    private static final String[] TIPS = {
            "오른쪽 Shift 를 누르면 언제든 다문 모드 메뉴가 열려요",
            "C 를 누르고 있으면 확대, 휠로 배율을 바꿀 수 있어요",
            "왼쪽 Alt 를 누르고 있으면 자유 시점으로 주변을 둘러봐요",
            "다문 최적화를 켜면 멀리 있는 몹·아이템·파티클을 줄여 FPS 가 올라가요",
            "HUD 편집에서 휠을 굴리면 HUD 크기를 바꿀 수 있어요",
            "1.7 애니메이션으로 옛날 PvP 손 동작을 그대로 즐겨요",
    };

    private static final int BW = 200, BH = 20, GAP = 4;

    private int top() {
        return Math.max(8, height / 2 - 100);
    }

    private int buttonsTop() {
        return top() + 86;
    }

    /** 버튼 위치: {x, y, w, h} */
    private int[][] buttons() {
        int x = width / 2 - BW / 2, y = buttonsTop();
        int small = (BW - 2 * GAP) / 3;
        return new int[][]{
                {x, y, BW, BH},
                {x, y + (BH + GAP), BW, BH},
                {x, y + 2 * (BH + GAP), BW, BH},
                {x, y + 3 * (BH + GAP) + 6, small, BH},
                {x + small + GAP, y + 3 * (BH + GAP) + 6, small, BH},
                {x + 2 * (small + GAP), y + 3 * (BH + GAP) + 6, BW - 2 * (small + GAP), BH},
        };
    }

    private static final String[] LABELS = {"싱글플레이", "멀티플레이", "다문 모드", "설정", "망토", "종료"};
    private static final String[][] ICONS = {Icons.PERSON, Icons.GLOBE, Icons.STAR, Icons.GEAR, Icons.CAPE, Icons.POWER};

    @Override
    public void render(Draw d, int mx, int my, float partial) {
        anim.frame();
        sky(d, width, height, mx, my);

        float open = opening(700);
        int oy = Math.round((1 - open) * 20);
        int t = top() + oy;
        int cx = width / 2;

        // 로고 뒤 빛
        for (int i = 6; i >= 1; i--) {
            int r = 18 + i * 9;
            Paint.round(d, cx - r, t + 26 - r / 2, r * 2, r, r / 2, Paint.alpha(Theme.ACCENT, 0.018f * open));
        }
        d.image("logo", cx - 98, t + 2, 50, 50);
        Paint.big(d, "DAMOON", cx - 42, t + 8, 3f, Paint.alpha(0xFFFFFFFF, open), true);
        d.text("C  L  I  E  N  T", cx - 40, t + 38, Paint.alpha(Theme.ACCENT, open), false);

        // 팁
        String tip = TIPS[(int) ((System.currentTimeMillis() / 6000) % TIPS.length)];
        float tf = (System.currentTimeMillis() % 6000) / 6000f;
        float ta = Math.min(1f, Math.min(tf * 8f, (1f - tf) * 8f)) * open;
        // 별(9칸) 왼쪽 여백 6, 별과 글자 사이 4, 오른쪽 여백 6
        int tw = d.textWidth(tip) + 25;
        Paint.round(d, cx - tw / 2, t + 58, tw, 15, 7, Paint.alpha(0xFF141A28, 0.8f * open));
        Paint.icon(d, Icons.STAR, cx - tw / 2 + 6, t + 61, 1f, Paint.alpha(Theme.ACCENT, ta));
        d.text(tip, cx - tw / 2 + 19, t + 62, Paint.alpha(Theme.DIM, ta), false);

        // 버튼
        int[][] bs = buttons();
        boolean capes = Damoon.platform.hasCapes();
        for (int i = 0; i < bs.length; i++) {
            int[] b = bs[i];
            float delay = Math.max(0f, Math.min(1f, opening(900) * 1.6f - i * 0.1f));
            int by = b[1] + oy + Math.round((1 - Anim.easeOut(delay)) * 12);
            boolean en = i != 4 || capes;
            boolean hov = en && Paint.in(mx, my, b[0], by, b[2], b[3]);
            Paint.button(d, b[0], by, b[2], b[3], LABELS[i], ICONS[i], anim.to("b" + i, hov ? 1f : 0f, 16f), i == 2, en);
        }

        // 계정
        String name = Damoon.game == null ? null : Damoon.game.playerName();
        if (name != null) {
            String s = name;
            int w = d.textWidth(s) + 24;
            Paint.round(d, width - w - 6, 6, w, 16, 8, 0xB0101520);
            Paint.outline(d, width - w - 6, 6, w, 16, 8, 0x22FFFFFF);
            Paint.icon(d, Icons.PERSON, width - w + 1, 10, 1f, Theme.ACCENT);
            d.text(s, width - w + 13, 10, Theme.TEXT, false);
        }

        // 아래
        d.gradient(0, height - 16, width, height, 0x00000000, 0x80000000);
        d.text("마인크래프트 " + Damoon.platform.mcVersion() + "  ·  다문 코어 " + Damoon.VERSION, 4, height - 11, Theme.FAINT, false);
        String c = "© Mojang AB";
        d.text(c, width - d.textWidth(c) - 4, height - 11, Theme.FAINT, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        int[][] bs = buttons();
        for (int i = 0; i < bs.length; i++) {
            int[] b = bs[i];
            if (!Paint.in(mx, my, b[0], b[1], b[2], b[3])) continue;
            switch (i) {
                case 0: Damoon.platform.singleplayer(self); break;
                case 1: Damoon.platform.multiplayer(self); break;
                case 2: go(new MenuUi()); break;
                case 3: Damoon.platform.options(self); break;
                case 4: if (Damoon.platform.hasCapes()) Damoon.platform.capes(self); break;
                default: Damoon.platform.quit(); break;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean escape() {
        return true;
    }

    @Override
    public boolean closeOnEsc() {
        return false;
    }

    /* ======================================================================
     * 배경 (다른 화면도 씀)
     * ==================================================================== */

    /** 밤하늘 + 별 + 별똥별 + 언덕 */
    public static void sky(Draw d, int w, int h, int mx, int my) {
        d.gradient(0, 0, w, h, 0xFF060812, 0xFF1B2438);
        // 지평선 쪽 보랏빛
        d.gradient(0, h / 2, w, h, 0x00000000, 0x302A1E5C);
        float px = (mx - w / 2f) / Math.max(1, w), py = (my - h / 2f) / Math.max(1, h);
        stars(d, w, h, 110, px, py);
        shootingStar(d, w, h);
        hills(d, w, h, px);
    }

    public static void stars(Draw d, int w, int h, int count) {
        stars(d, w, h, count, 0, 0);
    }

    private static void stars(Draw d, int w, int h, int count, float px, float py) {
        long t = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            long r = hash(i);
            int layer = (int) (r & 3);
            float depth = 2 + layer * 3;
            int sx = (int) (((r >>> 8) % 10000) * w / 10000 - px * depth) ;
            int sy = (int) (((r >>> 24) % 10000) * (h * 3 / 4) / 10000 - py * depth);
            float tw = 0.55f + 0.45f * (float) Math.sin(t / (700.0 + (r >>> 40) % 900) + i);
            int a = (int) ((60 + layer * 45) * tw);
            int c = (a << 24) | ((r >>> 50) % 5 == 0 ? 0xFFE7B0 : 0xFFFFFF);
            d.rect(sx, sy, sx + 1, sy + 1, c);
            if (layer == 3 && tw > 0.9f) {
                int g = (a / 3) << 24 | 0xFFFFFF;
                d.rect(sx - 1, sy, sx, sy + 1, g);
                d.rect(sx + 1, sy, sx + 2, sy + 1, g);
                d.rect(sx, sy - 1, sx + 1, sy, g);
                d.rect(sx, sy + 1, sx + 1, sy + 2, g);
            }
        }
    }

    private static void shootingStar(Draw d, int w, int h) {
        long t = System.currentTimeMillis();
        long cycle = 5200;
        long n = t / cycle;
        float p = (t % cycle) / 900f;
        if (p > 1f) return;
        long r = hash((int) n + 999);
        int sx = (int) (w * 0.15 + (r % 1000) * w * 0.7 / 1000);
        int sy = (int) ((r >>> 12) % Math.max(1, h / 4));
        int len = 46;
        int hx = sx + (int) (p * 140), hy = sy + (int) (p * 60);
        float fade = p < 0.8f ? 1f : (1f - p) / 0.2f;
        for (int k = 0; k < len; k++) {
            float a = (1f - k / (float) len) * fade;
            int x = hx - k * 7 / 3, y = hy - k;
            d.rect(x, y, x + 1, y + 1, Paint.alpha(0xFFFFFFFF, a));
        }
    }

    private static void hills(Draw d, int w, int h, float px) {
        // 뒤 언덕
        for (int x = 0; x < w; x += 4) {
            double xx = x + px * 6;
            int hh = (int) (28 + 14 * Math.sin(xx / 61.0) + 8 * Math.sin(xx / 23.0 + 1.3));
            hh -= hh % 4;
            d.rect(x, h - hh - 18, x + 4, h, 0xFF0E1322);
        }
        // 앞 언덕
        for (int x = 0; x < w; x += 4) {
            double xx = x + px * 14;
            int hh = (int) (14 + 9 * Math.sin(xx / 47.0 + 2.1) + 5 * Math.sin(xx / 17.0));
            hh -= hh % 4;
            d.rect(x, h - hh, x + 4, h, 0xFF080B14);
            d.rect(x, h - hh, x + 4, h - hh + 1, 0x1E8FA8FF);
        }
    }

    private static long hash(int i) {
        long x = i * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        x = x ^ (x >>> 31);
        return x & Long.MAX_VALUE;
    }
}
