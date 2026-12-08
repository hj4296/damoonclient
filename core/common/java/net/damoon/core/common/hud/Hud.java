package net.damoon.core.common.hud;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Combat;
import net.damoon.core.common.Cps;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Draw;
import net.damoon.core.common.Game;
import net.damoon.core.common.Setting;
import net.damoon.core.common.Stats;
import net.damoon.core.common.ui.Anim;
import net.damoon.core.common.ui.Paint;
import net.damoon.core.common.ui.Theme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 다문 HUD: 모든 요소와 십자선 */
public final class Hud {
    private static final Anim ANIM = new Anim();
    private static final List<HudElement> ELEMENTS = new ArrayList<HudElement>();

    /** HUD 편집 화면이 열려 있으면 (게임 HUD 를 겹쳐 그리지 않음) */
    public static volatile long editingUntil;

    private Hud() {}

    public static List<HudElement> elements() {
        return Collections.unmodifiableList(ELEMENTS);
    }

    public static HudElement get(String id) {
        for (HudElement e : ELEMENTS) if (e.id.equals(id)) return e;
        return null;
    }

    static int accent(String id) {
        return Cfg.integer(id, "color") == Setting.RAINBOW ? Setting.rainbow(0) : Theme.ACCENT;
    }

    /** 게임 화면 위에 HUD 그리기 (버전별 HUD 콜백에서 부름) */
    public static void render(Draw d, Game g) {
        if (!g.inWorld()) return;
        ANIM.frame();
        if (!g.debugOpen() && System.currentTimeMillis() > editingUntil) {
            for (HudElement e : ELEMENTS) {
                if (!Cfg.on(e.id) || !e.visible(g, false)) continue;
                drawAt(d, g, e, false);
            }
        }
        if (Cfg.on("crosshair") && g.firstPerson() && !g.debugOpen()) crosshair(d, d.width() / 2, d.height() / 2);
    }

    /** 요소 하나를 저장된 위치에 (배율 적용) */
    public static int[] drawAt(Draw d, Game g, HudElement e, boolean preview) {
        int[] b = bounds(d, g, e, preview);
        d.push();
        d.translate(b[0], b[1]);
        d.scale(e.scale());
        e.draw(d, g, preview);
        d.pop();
        return b;
    }

    /** {x, y, 화면에서의 너비, 높이} */
    public static int[] bounds(Draw d, Game g, HudElement e, boolean preview) {
        float s = e.scale();
        int w = Math.round(e.w(d, g, preview) * s), h = Math.round(e.h(d, g, preview) * s);
        int sw = d.width(), sh = d.height();
        int[] p = Cfg.pos(e.id);
        if (p == null) p = e.defaultPos(sw, sh, w, h);
        int x = Math.max(0, Math.min(p[0], sw - w)), y = Math.max(0, Math.min(p[1], sh - h));
        return new int[]{x, y, w, h};
    }

    /* ======================================================================
     * 글자 한두 줄짜리 요소
     * ==================================================================== */

    abstract static class TextHud extends HudElement {
        private final int dx, dy;

        TextHud(String id, int dx, int dy) {
            super(id);
            this.dx = dx;
            this.dy = dy;
        }

        abstract String[] lines(Game g, boolean preview);

        public int w(Draw d, Game g, boolean preview) {
            int w = 0;
            for (String l : lines(g, preview)) w = Math.max(w, d.textWidth(l));
            return w + 12;
        }

        public int h(Draw d, Game g, boolean preview) {
            return lines(g, preview).length * 10 + 6;
        }

        public int[] defaultPos(int sw, int sh, int w, int h) {
            return new int[]{dx < 0 ? sw + dx - w : dx, dy < 0 ? sh + dy - h : dy};
        }

        public void draw(Draw d, Game g, boolean preview) {
            String[] ls = lines(g, preview);
            int w = w(d, g, preview), h = h(d, g, preview);
            box(d, w, h);
            for (int i = 0; i < ls.length; i++) {
                d.text(ls[i], 7, 4 + i * 10, i == 0 ? color(i * 8) : Paint.mix(color(i * 8), Theme.DIM, 0.45f), true);
            }
        }
    }

    static {
        ELEMENTS.add(new TextHud("fps", 4, 4) {
            String[] lines(Game g, boolean p) { return new String[]{g.fps() + " FPS"}; }
        });
        ELEMENTS.add(new TextHud("cps", 4, 22) {
            String[] lines(Game g, boolean p) { return new String[]{Cps.left() + " | " + Cps.right() + " CPS"}; }
        });
        ELEMENTS.add(new TextHud("ping", 4, 40) {
            String[] lines(Game g, boolean p) { return new String[]{g.ping() + " ms"}; }
        });
        ELEMENTS.add(new TextHud("coords", 4, 58) {
            String[] lines(Game g, boolean p) {
                String xyz = String.format(Locale.ROOT, "XYZ %d / %d / %d", (int) Math.floor(g.x()), (int) Math.floor(g.y()), (int) Math.floor(g.z()));
                if (!Cfg.flag("coords", "direction")) return new String[]{xyz};
                return new String[]{xyz, "방향 " + facing(g.yaw())};
            }
        });
        ELEMENTS.add(new Keystrokes());
        ELEMENTS.add(new Armor());
        ELEMENTS.add(new Potions());
        ELEMENTS.add(new TextHud("clock", -4, -4) {
            String[] lines(Game g, boolean p) {
                String f = Cfg.flag("clock", "h24") ? "HH:mm" : "a h:mm";
                if (Cfg.flag("clock", "seconds")) f += ":ss";
                return new String[]{new SimpleDateFormat(f, Locale.KOREAN).format(new Date())};
            }
        });
        ELEMENTS.add(new TextHud("speed", 4, 176) {
            String[] lines(Game g, boolean p) { return new String[]{String.format(Locale.ROOT, "%.2f 블록/초", Stats.speed())}; }
        });
        ELEMENTS.add(new TextHud("memory", 4, 194) {
            String[] lines(Game g, boolean p) {
                Runtime r = Runtime.getRuntime();
                long used = r.totalMemory() - r.freeMemory(), max = r.maxMemory();
                return new String[]{String.format(Locale.ROOT, "메모리 %d%%  %.1f / %.1f GB", used * 100 / max, used / 1073741824.0, max / 1073741824.0)};
            }
        });
        ELEMENTS.add(new TextHud("server", 4, 212) {
            String[] lines(Game g, boolean p) {
                String s = g.server();
                return new String[]{s == null ? "싱글플레이" : s};
            }
        });
        ELEMENTS.add(new Compass());
        ELEMENTS.add(new TextHud("reach", 0, 0) {
            String[] lines(Game g, boolean p) {
                double r = Combat.reach();
                if (p && r < 0) r = 3.0;
                return new String[]{r < 0 ? "리치 -" : String.format(Locale.ROOT, "리치 %.2f", r)};
            }

            public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{sw / 2 + 96, sh - 22 - h}; }
        });
        ELEMENTS.add(new TextHud("combo", 0, 0) {
            String[] lines(Game g, boolean p) { return new String[]{"콤보 " + (p && Combat.combo() == 0 ? 3 : Combat.combo())}; }

            public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{sw / 2 + 96, sh - 40 - h}; }
        });
        ELEMENTS.add(new Target());
    }

    static String facing(float yaw) {
        float h = ((yaw % 360) + 360 + 180) % 360; // 0 = 북
        String[] names = {"북 (-Z)", "북동", "동 (+X)", "남동", "남 (+Z)", "남서", "서 (-X)", "북서"};
        return names[Math.round(h / 45f) % 8];
    }

    /* ======================================================================
     * 키스트로크
     * ==================================================================== */

    static final class Keystrokes extends HudElement {
        private static final int K = 22, GAP = 2;

        Keystrokes() {
            super("keystrokes");
        }

        public int w(Draw d, Game g, boolean p) { return K * 3 + GAP * 2; }

        public int h(Draw d, Game g, boolean p) {
            int h = K * 2 + GAP;
            if (Cfg.flag(id, "mouse")) h += K + GAP;
            if (Cfg.flag(id, "space")) h += 10 + GAP;
            return h;
        }

        public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{4, 90}; }

        private void key(Draw d, Game g, int key, int x, int y, int w, int h, String label) {
            float t = ANIM.to("key" + key, g.keyDown(key) ? 1f : 0f, 22f);
            int on = color(x + y);
            int bg = background() ? 0x9A0A0D14 : 0x30000000;
            Paint.round(d, x, y, w, h, 3, Paint.mix(bg, Paint.withAlpha(on, 0xE6), t));
            if (label.isEmpty()) {
                int c = Paint.mix(on, 0xFF14110A, t);
                d.rect(x + w / 2 - 12, y + h / 2, x + w / 2 + 12, y + h / 2 + 1, c);
                return;
            }
            int c = Paint.mix(on, 0xFF14110A, t);
            Paint.centered(d, label, x + w / 2, y + (h - 8) / 2, c, t < 0.5f);
        }

        public void draw(Draw d, Game g, boolean p) {
            key(d, g, Game.KEY_FORWARD, K + GAP, 0, K, K, label(g, Game.KEY_FORWARD, "W"));
            int r2 = K + GAP;
            key(d, g, Game.KEY_LEFT, 0, r2, K, K, label(g, Game.KEY_LEFT, "A"));
            key(d, g, Game.KEY_BACK, K + GAP, r2, K, K, label(g, Game.KEY_BACK, "S"));
            key(d, g, Game.KEY_RIGHT, (K + GAP) * 2, r2, K, K, label(g, Game.KEY_RIGHT, "D"));
            int y = r2 + K + GAP, full = K * 3 + GAP * 2;
            if (Cfg.flag(id, "mouse")) {
                int half = (full - GAP) / 2;
                key(d, g, Game.KEY_ATTACK, 0, y, half, K, "LMB " + Cps.left());
                key(d, g, Game.KEY_USE, half + GAP, y, full - half - GAP, K, "RMB " + Cps.right());
                y += K + GAP;
            }
            if (Cfg.flag(id, "space")) key(d, g, Game.KEY_JUMP, 0, y, full, 10, "");
        }

        private static String label(Game g, int key, String fallback) {
            String s = g.keyName(key);
            return s == null || s.isEmpty() || s.length() > 3 ? fallback : s.toUpperCase(Locale.ROOT);
        }
    }

    /* ======================================================================
     * 갑옷
     * ==================================================================== */

    static final class Armor extends HudElement {
        Armor() {
            super("armor");
        }

        private boolean horizontal() {
            return Cfg.integer(id, "layout") == 1;
        }

        public int w(Draw d, Game g, boolean p) { return horizontal() ? 4 * 40 + 2 : 58; }

        public int h(Draw d, Game g, boolean p) { return horizontal() ? 22 : 4 * 18 + 4; }

        public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{sw - w - 4, sh - h - 24}; }

        public boolean visible(Game g, boolean p) {
            if (p) return true;
            for (Object o : g.armor()) if (o != null) return true;
            return false;
        }

        public void draw(Draw d, Game g, boolean p) {
            Object[] armor = g.armor();
            int w = w(d, g, p), h = h(d, g, p);
            if (background()) Paint.round(d, 0, 0, w, h, 3, 0x9A0A0D14);
            for (int i = 0; i < 4; i++) {
                int x = horizontal() ? 2 + i * 40 : 2, y = horizontal() ? 3 : 2 + i * 18;
                Object s = armor[i];
                if (s == null) {
                    if (p) Paint.round(d, x + 2, y + 2, 12, 12, 2, 0x30FFFFFF);
                    continue;
                }
                d.item(s, x, y);
                int[] dur = g.durability(s);
                if (dur != null && dur[1] > 0) {
                    float ratio = (float) dur[0] / dur[1];
                    int c = ratio > 0.5f ? Theme.GOOD : ratio > 0.2f ? Theme.WARN : Theme.BAD;
                    d.text(String.valueOf(dur[0]), x + 19, y + 4, c, true);
                }
            }
        }
    }

    /* ======================================================================
     * 포션 효과
     * ==================================================================== */

    static final class Potions extends HudElement {
        private static final List<String[]> SAMPLE = Arrays.asList(new String[]{"신속 II", "1:30"}, new String[]{"힘", "0:45"});

        Potions() {
            super("potions");
        }

        private List<String[]> lines(Game g, boolean p) {
            List<String[]> l = g.effects();
            return p && l.isEmpty() ? SAMPLE : l;
        }

        public int w(Draw d, Game g, boolean p) {
            int w = 90;
            for (String[] l : lines(g, p)) w = Math.max(w, d.textWidth(l[0]) + d.textWidth(l[1]) + 22);
            return w;
        }

        public int h(Draw d, Game g, boolean p) { return Math.max(16, lines(g, p).size() * 12 + 6); }

        public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{sw - w - 4, 24}; }

        public boolean visible(Game g, boolean p) { return p || !g.effects().isEmpty(); }

        public void draw(Draw d, Game g, boolean p) {
            List<String[]> ls = lines(g, p);
            int w = w(d, g, p), h = h(d, g, p);
            if (background()) {
                Paint.round(d, 0, 0, w, h, 3, 0x9A0A0D14);
                d.rect(w - 2, 2, w, h - 2, accent(id));
            }
            int y = 4;
            for (int i = 0; i < ls.size(); i++) {
                String[] l = ls.get(i);
                d.text(l[0], 5, y, color(i * 10), true);
                d.text(l[1], w - 7 - d.textWidth(l[1]), y, Theme.DIM, true);
                y += 12;
            }
        }
    }

    /* ======================================================================
     * 나침반 띠
     * ==================================================================== */

    static final class Compass extends HudElement {
        private static final int W = 180, H = 18;

        Compass() {
            super("compass");
        }

        public int w(Draw d, Game g, boolean p) { return W; }

        public int h(Draw d, Game g, boolean p) { return H; }

        public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{(sw - w) / 2, 2}; }

        public void draw(Draw d, Game g, boolean p) {
            if (background()) Paint.round(d, 0, 0, W, H, 3, 0x9A0A0D14);
            float heading = ((g.yaw() % 360) + 360 + 180) % 360;
            int c = color(0);
            d.push();
            for (int deg = 0; deg < 360; deg += 15) {
                float diff = deg - heading;
                while (diff < -180) diff += 360;
                while (diff > 180) diff -= 360;
                float x = W / 2f + diff * 1.4f;
                if (x < 6 || x > W - 6) continue;
                int xi = Math.round(x);
                float edge = Math.min(x - 6, W - 6 - x) / 30f;
                int col = Paint.alpha(c, Math.min(1f, edge));
                if (deg % 90 == 0) {
                    String n = deg == 0 ? "북" : deg == 90 ? "동" : deg == 180 ? "남" : "서";
                    Paint.centered(d, n, xi, 5, deg == 0 ? Paint.alpha(Theme.BAD, Math.min(1f, edge)) : col, true);
                } else if (deg % 45 == 0) {
                    d.rect(xi, 6, xi + 1, 12, Paint.alpha(col, 0.8f));
                } else {
                    d.rect(xi, 8, xi + 1, 11, Paint.alpha(col, 0.45f));
                }
            }
            d.pop();
            d.rect(W / 2, 1, W / 2 + 1, 4, Theme.ACCENT);
            d.rect(W / 2 - 1, 1, W / 2 + 2, 2, Theme.ACCENT);
        }
    }

    /* ======================================================================
     * 상대 정보
     * ==================================================================== */

    static final class Target extends HudElement {
        private static final int W = 130, H = 34;

        Target() {
            super("target");
        }

        public int w(Draw d, Game g, boolean p) { return W; }

        public int h(Draw d, Game g, boolean p) { return H; }

        public int[] defaultPos(int sw, int sh, int w, int h) { return new int[]{sw / 2 + 14, sh / 2 + 14}; }

        public boolean visible(Game g, boolean p) { return p || Combat.target(g) != null; }

        public void draw(Draw d, Game g, boolean p) {
            Object t = Combat.target(g);
            String name = t == null ? "상대 이름" : g.name(t);
            float hp = t == null ? 15f : g.health(t), max = t == null ? 20f : Math.max(1f, g.maxHealth(t));
            float ratio = Math.max(0f, Math.min(1f, hp / max));
            float shown = ANIM.to("targethp", ratio, 10f);
            if (background()) Paint.round(d, 0, 0, W, H, 4, 0xB00A0D14);
            d.text(Paint.fit(d, name, W - 12), 6, 5, color(0), true);
            String hpText = String.format(Locale.ROOT, "%.1f / %.0f", hp, max);
            d.text(hpText, W - 6 - d.textWidth(hpText), 17, Theme.DIM, true);
            int barW = W - 12 - d.textWidth(hpText) - 6;
            Paint.round(d, 6, 19, barW, 5, 2, 0x50000000);
            int col = Paint.mix(Theme.BAD, Theme.GOOD, ratio);
            Paint.round(d, 6, 19, Math.max(4, (int) (barW * shown)), 5, 2, col);
        }
    }

    /* ======================================================================
     * 십자선
     * ==================================================================== */

    public static void crosshair(Draw d, int cx, int cy) {
        int shape = Cfg.integer("crosshair", "shape");
        int c = Setting.colorOf(Cfg.integer("crosshair", "color"), 0);
        int size = Cfg.integer("crosshair", "size"), gap = Cfg.integer("crosshair", "gap"), t = Cfg.integer("crosshair", "thick");
        boolean outline = Cfg.flag("crosshair", "outline");
        List<int[]> rects = new ArrayList<int[]>();
        int half = t / 2;
        boolean cross = shape == 0 || shape == 3 || shape == 4;
        if (cross) {
            if (shape != 4) rects.add(new int[]{cx - half, cy - gap - size, cx - half + t, cy - gap});
            rects.add(new int[]{cx - half, cy + gap + 1, cx - half + t, cy + gap + 1 + size});
            rects.add(new int[]{cx - gap - size, cy - half, cx - gap, cy - half + t});
            rects.add(new int[]{cx + gap + 1, cy - half, cx + gap + 1 + size, cy - half + t});
        }
        if (shape == 1 || shape == 3) rects.add(new int[]{cx - half, cy - half, cx - half + t, cy - half + t});
        if (shape == 2) {
            int r = Math.max(2, size);
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI * 2 / 32;
                int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
                rects.add(new int[]{x, y, x + t, y + t});
            }
        }
        if (outline) for (int[] r : rects) d.rect(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xC0000000);
        for (int[] r : rects) d.rect(r[0], r[1], r[2], r[3], c);
    }

    /** 다문 설정에서 미리보기용 (Damoon 패키지 밖에서 쓰지 않음) */
    static Game game() {
        return Damoon.game;
    }
}
