package net.damoon.core.common.ui;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Draw;
import net.damoon.core.common.Module;
import net.damoon.core.common.Perf;
import net.damoon.core.common.Module.Category;
import net.damoon.core.common.Modules;
import net.damoon.core.common.Setting;
import net.damoon.core.common.hud.Hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 다문 모드 메뉴 (오른쪽 Shift): 왼쪽 분류, 오른쪽 모드 카드, 모드별 설정 화면 */
public class MenuUi extends Ui {
    private static final int CARD_MIN = 132, CARD_H = 58, GAP = 6, ROW_H = 24, PREVIEW_H = 50;

    private Category cat = Category.ALL;
    private String search = "";
    private boolean searchFocus;
    private Module page;
    private float scrollTarget, pageScrollTarget;
    private Setting dragging;

    // 배치
    private int px, py, pw, ph, sbw, cx, cw, gridTop, gridBottom, cols, cardW;

    public MenuUi() {}

    /** 처음부터 이 모드의 설정 화면을 엶 */
    public MenuUi(Module open) {
        this.page = open;
        if (open != null) this.cat = open.category;
    }

    @Override
    public void resize(int w, int h) {
        super.resize(w, h);
        pw = Math.min(w - 16, 470);
        ph = Math.min(h - 16, 290);
        px = (w - pw) / 2;
        py = (h - ph) / 2;
        sbw = pw < 340 ? 86 : 108;
        cx = px + sbw;
        cw = pw - sbw;
        gridTop = py + 34;
        gridBottom = py + ph - 8;
        cols = Math.max(1, (cw - 20 + GAP) / (CARD_MIN + GAP));
        cardW = (cw - 20 - (cols - 1) * GAP) / cols;
    }

    private List<Module> list() {
        List<Module> out = new ArrayList<Module>();
        String q = search.trim().toLowerCase(Locale.ROOT);
        for (Module m : Modules.all()) {
            if (q.isEmpty()) {
                if (cat != Category.ALL && m.category != cat) continue;
            } else if (!m.name.toLowerCase(Locale.ROOT).contains(q) && !m.desc.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            out.add(m);
        }
        return out;
    }

    private int maxScroll(int count) {
        int rows = (count + cols - 1) / cols;
        int content = rows * (CARD_H + GAP) - GAP + 4;
        return Math.max(0, content - (gridBottom - gridTop));
    }

    private int pageTop() {
        return py + 74;
    }

    private int pageMaxScroll() {
        if (page == null) return 0;
        int content = page.settings().size() * ROW_H + (page.hud ? ROW_H + 6 : 0) + ("crosshair".equals(page.id) ? PREVIEW_H : 0) + 8;
        return Math.max(0, content - (gridBottom - pageTop()));
    }

    /* ======================================================================
     * 그리기
     * ==================================================================== */

    @Override
    public void render(Draw d, int mx, int my, float partial) {
        anim.frame();
        float open = opening(280);
        boolean world = Damoon.game != null && Damoon.game.inWorld();
        if (!world) {
            d.gradient(0, 0, width, height, 0xFF0B0D14, 0xFF1A2030);
            TitleUi.stars(d, width, height, 50);
        } else {
            d.rect(0, 0, width, height, Paint.alpha(0xB4050608, open));
        }
        int oy = Math.round((1 - open) * 16);
        my -= oy;
        d.push();
        d.translate(0, oy);

        Paint.shadow(d, px, py, pw, ph, 9, 7, 170);
        Paint.roundGradient(d, px, py, pw, ph, 9, Theme.PANEL_TOP, Theme.PANEL);
        Paint.round(d, px, py, sbw, ph, 9, Theme.SIDEBAR);
        d.rect(px + sbw - 9, py, px + sbw, py + ph, Theme.SIDEBAR);
        d.rect(px + sbw, py + 8, px + sbw + 1, py + ph - 8, Theme.LINE);
        Paint.outline(d, px, py, pw, ph, 9, 0x2AFFFFFF);
        // 위쪽 금색 빛
        d.gradient(px + 20, py, px + pw - 20, py + 1, Paint.alpha(Theme.ACCENT, 0.5f), Paint.alpha(Theme.ACCENT, 0.5f));

        drawSidebar(d, mx, my);
        if (page == null) drawGrid(d, mx, my);
        else drawPage(d, mx, my);

        d.pop();
    }

    private void drawSidebar(Draw d, int mx, int my) {
        d.image("logo", px + 10, py + 9, 22, 22);
        d.text("§lDAMOON", px + 36, py + 11, Theme.TEXT, true);
        d.text("C L I E N T", px + 36, py + 22, Theme.ACCENT, false);

        int y = py + 42;
        for (Category c : Category.values()) {
            boolean sel = c == cat && search.isEmpty();
            boolean hov = Paint.in(mx, my, px + 6, y, sbw - 12, 18);
            float h = anim.to("cat" + c, sel ? 1f : hov ? 0.55f : 0f, 16f);
            if (h > 0.01f) Paint.round(d, px + 6, y, sbw - 12, 18, 4, Paint.alpha(0xFFFFFFFF, 0.06f + 0.05f * h));
            float bar = anim.to("catbar" + c, sel ? 1f : 0f, 14f);
            if (bar > 0.01f) d.rect(px + 6, y + 9 - (int) (5 * bar), px + 8, y + 9 + (int) (5 * bar), c.color);
            Paint.icon(d, c.icon, px + 13, y + 4, 1f, sel ? c.color : Paint.mix(Theme.FAINT, c.color, h));
            d.text(c.label, px + 27, y + 5, sel ? Theme.TEXT : Paint.mix(Theme.DIM, Theme.TEXT, h), false);
            int[] n = count(c);
            String cnt = String.valueOf(n[0]);
            if (sbw > 96) d.text(cnt, px + sbw - 10 - d.textWidth(cnt), y + 5, n[0] > 0 ? Paint.alpha(c.color, 0.8f) : Theme.FAINT, false);
            y += 20;
        }

        int by = py + ph - 48;
        boolean hh = Paint.in(mx, my, px + 8, by, sbw - 16, 18);
        Paint.button(d, px + 8, by, sbw - 16, 18, "HUD 편집", Icons.MOVE, anim.to("btnhud", hh ? 1f : 0f, 16f), false, true);
        boolean capes = Damoon.platform.hasCapes();
        boolean hc = capes && Paint.in(mx, my, px + 8, by + 22, sbw - 16, 18);
        Paint.button(d, px + 8, by + 22, sbw - 16, 18, "망토", Icons.CAPE, anim.to("btncape", hc ? 1f : 0f, 16f), false, capes);
    }

    /** {켜진 수, 전체} */
    private int[] count(Category c) {
        int on = 0, all = 0;
        for (Module m : Modules.all()) {
            if (c != Category.ALL && m.category != c) continue;
            all++;
            if (m.on()) on++;
        }
        return new int[]{on, all};
    }

    private void drawHeader(Draw d, int mx, int my) {
        String title = search.isEmpty() ? cat.label : "검색";
        d.text("§l" + title, cx + 12, py + 13, Theme.TEXT, false);
        int[] n = count(search.isEmpty() ? cat : Category.ALL);
        String sub = search.isEmpty() ? n[0] + " / " + n[1] + " 켜짐" : list().size() + "개 찾음";
        d.text(sub, cx + 18 + d.textWidth("§l" + title), py + 13, Theme.FAINT, false);

        int sw = Math.min(124, cw / 2 - 10), sx = px + pw - 12 - sw, sy = py + 9;
        boolean hov = Paint.in(mx, my, sx, sy, sw, 16);
        float f = anim.to("search", searchFocus ? 1f : hov ? 0.4f : 0f, 16f);
        Paint.round(d, sx, sy, sw, 16, 5, 0xFF0C0F16);
        Paint.outline(d, sx, sy, sw, 16, 5, Paint.mix(0x24FFFFFF, Theme.ACCENT, f));
        Paint.icon(d, Icons.SEARCH, sx + 5, sy + 4, 1f, Paint.mix(Theme.FAINT, Theme.ACCENT, f));
        if (search.isEmpty() && !searchFocus) {
            d.text("모드 검색", sx + 17, sy + 4, Theme.FAINT, false);
        } else {
            String shown = search;
            while (d.textWidth(shown) > sw - 24 && shown.length() > 0) shown = shown.substring(1);
            d.text(shown, sx + 17, sy + 4, Theme.TEXT, false);
            if (searchFocus && (System.currentTimeMillis() / 500) % 2 == 0) {
                int cxp = sx + 17 + d.textWidth(shown);
                d.rect(cxp + 1, sy + 3, cxp + 2, sy + 13, Theme.ACCENT);
            }
        }
    }

    private void drawGrid(Draw d, int mx, int my) {
        drawHeader(d, mx, my);
        List<Module> list = list();
        int max = maxScroll(list.size());
        scrollTarget = Math.max(0, Math.min(max, scrollTarget));
        float scroll = anim.to("scroll", scrollTarget, 18f);
        boolean inGrid = my >= gridTop && my < gridBottom;

        d.scissor(cx + 1, gridTop, px + pw - 1, gridBottom);
        for (int i = 0; i < list.size(); i++) {
            int x = cx + 10 + (i % cols) * (cardW + GAP);
            int y = gridTop + (i / cols) * (CARD_H + GAP) - Math.round(scroll);
            if (y + CARD_H < gridTop || y > gridBottom) continue;
            drawCard(d, list.get(i), x, y, inGrid ? mx : -1, inGrid ? my : -1);
        }
        d.endScissor();
        if (list.isEmpty()) {
            Paint.centered(d, "찾는 모드가 없어요", cx + cw / 2, (gridTop + gridBottom) / 2 - 4, Theme.FAINT, false);
        }
        // 위아래 흐림
        d.gradient(cx + 1, gridTop, px + pw - 1, gridTop + 6, 0x60121620, 0x00121620);
        d.gradient(cx + 1, gridBottom - 6, px + pw - 1, gridBottom, 0x00121620, 0x80121620);
        scrollbar(d, scroll, max, gridTop, gridBottom);
    }

    private void scrollbar(Draw d, float scroll, int max, int top, int bottom) {
        if (max <= 0) return;
        int h = bottom - top, bar = Math.max(18, h * h / (h + max));
        int y = top + (int) ((h - bar) * scroll / max);
        int x = px + pw - 5;
        Paint.round(d, x, top, 2, h, 1, 0x14FFFFFF);
        Paint.round(d, x, y, 2, bar, 1, 0x70FFFFFF);
    }

    private void drawCard(Draw d, Module m, int x, int y, int mx, int my) {
        boolean hov = Paint.in(mx, my, x, y, cardW, CARD_H);
        float h = anim.to("card" + m.id, hov ? 1f : 0f, 16f);
        boolean on = m.on();
        float t = anim.to("tog" + m.id, on ? 1f : 0f, 14f);
        int cc = m.category.color;

        Paint.round(d, x, y - Math.round(h), cardW, CARD_H, 6, Paint.mix(Theme.CARD, Theme.CARD_HOVER, h));
        y -= Math.round(h);
        Paint.outline(d, x, y, cardW, CARD_H, 6, Paint.mix(Paint.alpha(on ? cc : 0xFFFFFFFF, on ? 0.30f : 0.07f), Paint.alpha(Theme.ACCENT, 0.9f), h * 0.85f));
        d.rect(x + 6, y + 1, x + cardW - 6, y + 2, 0x0EFFFFFF);
        Paint.iconTile(d, m.icon, x + 7, y + 7, 22, cc, on);

        int nameW = cardW - 36 - 6;
        String badge = m.recommended ? "추천" : null;
        if (badge != null) nameW -= d.textWidth(badge) + 8;
        String name = Paint.fit(d, m.name, nameW);
        d.text(name, x + 35, y + 8, on ? Theme.TEXT : Paint.mix(Theme.DIM, Theme.TEXT, 0.6f), false);
        if (badge != null) {
            int bx = x + 35 + d.textWidth(name) + 4;
            Paint.round(d, bx, y + 6, d.textWidth(badge) + 6, 12, 3, Paint.alpha(Theme.ACCENT, 0.18f));
            d.text(badge, bx + 3, y + 8, Theme.ACCENT, false);
        }
        // 설명 (두 줄)
        drawWrapped(d, desc(m), x + 35, y + 20, cardW - 41, 2, Theme.DIM);

        // 아래 줄: 설정 버튼, 단축키, 스위치
        int by = y + CARD_H - 15;
        if (!m.settings().isEmpty()) {
            boolean gh = Paint.in(mx, my, x + 6, by - 2, 40, 13);
            int gc = gh ? Theme.ACCENT : Theme.FAINT;
            Paint.icon(d, Icons.GEAR, x + 8, by + 1, 0.78f, gc);
            d.text("설정", x + 17, by + 1, gc, false);
        }
        if (m.keyHint != null) {
            String k = m.keyHint;
            int kw = d.textWidth(k) + 6, kx = x + cardW - 34 - kw;
            Paint.round(d, kx, by - 1, kw, 11, 2, 0x22FFFFFF);
            d.text(k, kx + 3, by + 1, Theme.DIM, false);
        }
        boolean th = Paint.in(mx, my, x + cardW - 30, by - 2, 24, 14);
        Paint.toggle(d, x + cardW - 29, by - 1, 22, 11, t, th);
    }

    /** 줄 바꿈해서 최대 maxLines 줄 */
    private static void drawWrapped(Draw d, String s, int x, int y, int maxW, int maxLines, int color) {
        List<String> lines = wrap(d, s, maxW);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            String l = lines.get(i);
            if (i == maxLines - 1 && lines.size() > maxLines) l = Paint.fit(d, l + "…", maxW);
            d.text(l, x, y + i * 10, color, false);
        }
    }

    static List<String> wrap(Draw d, String s, int maxW) {
        List<String> out = new ArrayList<String>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (d.textWidth(next) <= maxW || line.length() == 0) {
                if (d.textWidth(next) > maxW) { // 단어 하나가 너무 길면 글자 단위로
                    StringBuilder cur = new StringBuilder(line.length() == 0 ? "" : line + " ");
                    for (char ch : word.toCharArray()) {
                        if (d.textWidth(cur.toString() + ch) > maxW && cur.length() > 0) {
                            out.add(cur.toString());
                            cur.setLength(0);
                        }
                        cur.append(ch);
                    }
                    line = cur;
                } else {
                    line = new StringBuilder(next);
                }
            } else {
                out.add(line.toString());
                line = new StringBuilder(word);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** 설명. EntityCulling 모드가 같은 일을 하고 있으면 겹치지 않게 다문 쪽이 쉰다고 알려 줌 */
    private static String desc(Module m) {
        if (("occlusion".equals(m.id) || "tickcull".equals(m.id)) && Perf.replacedByMod()) {
            return "EntityCulling 모드가 이 일을 하고 있어서, 겹치지 않게 다문 쪽은 쉬고 있어요";
        }
        if ("leaves".equals(m.id) && Perf.leavesByMod()) {
            return "MoreCulling 모드가 이 일을 하고 있어서, 겹치지 않게 다문 쪽은 쉬고 있어요";
        }
        return m.desc;
    }

    /* ---------- 설정 화면 ---------- */

    private void drawPage(Draw d, int mx, int my) {
        Module m = page;
        boolean bh = Paint.in(mx, my, cx + 10, py + 9, 54, 16);
        Paint.button(d, cx + 10, py + 9, 54, 16, "‹ 목록", null, anim.to("back", bh ? 1f : 0f, 16f), false, true);

        boolean on = m.on();
        float t = anim.to("tog" + m.id, on ? 1f : 0f, 14f);
        Paint.iconTile(d, m.icon, cx + 12, py + 32, 30, m.category.color, on);
        Paint.big(d, "§l" + m.name, cx + 50, py + 34, 1.15f, Theme.TEXT, false);
        d.text(Paint.fit(d, desc(m), cw - 100), cx + 50, py + 49, Theme.DIM, false);
        if (m.keyHint != null) d.text("단축키: " + m.keyHint + " (조작 설정에서 바꿀 수 있어요)", cx + 50, py + 60, Theme.FAINT, false);
        boolean th = Paint.in(mx, my, px + pw - 44, py + 36, 30, 15);
        Paint.toggle(d, px + pw - 42, py + 37, 28, 13, t, th);
        d.rect(cx + 10, py + 70, px + pw - 10, py + 71, Theme.LINE);

        int top = pageTop();
        int max = pageMaxScroll();
        pageScrollTarget = Math.max(0, Math.min(max, pageScrollTarget));
        float scroll = anim.to("pscroll", pageScrollTarget, 18f);
        boolean inRows = my >= top && my < gridBottom;
        d.scissor(cx + 1, top, px + pw - 1, gridBottom);
        int y = top - Math.round(scroll);
        List<Setting> ss = m.settings();
        if (ss.isEmpty()) {
            d.text("이 모드는 따로 설정할 것이 없어요. 켜고 끄기만 하면 돼요.", cx + 14, y + 8, Theme.FAINT, false);
        }
        for (Setting s : ss) {
            drawRow(d, m, s, y, inRows ? mx : -1, inRows ? my : -1, on);
            y += ROW_H;
        }
        if ("crosshair".equals(m.id)) {
            d.text("미리 보기", cx + 14, y + 7, on ? Theme.TEXT : Theme.DIM, false);
            int bx = rowControlX() - 64, byy = y + 2;
            d.gradient(bx, byy, bx + 64, byy + 44, 0xFF6E9BD1, 0xFF9CC0E8);
            d.rect(bx, byy + 30, bx + 64, byy + 44, 0xFF5E8A4A);
            Paint.outline(d, bx, byy, 64, 44, 3, 0x40FFFFFF);
            Hud.crosshair(d, bx + 32, byy + 22);
            y += PREVIEW_H;
        }
        if (m.hud) {
            boolean eh = inRows && Paint.in(mx, my, cx + 12, y + 6, 110, 18);
            Paint.button(d, cx + 12, y + 6, 110, 18, "위치·크기 옮기기", Icons.MOVE, anim.to("hudedit", eh ? 1f : 0f, 16f), true, true);
        }
        d.endScissor();
        scrollbar(d, scroll, max, top, gridBottom);
    }

    private int rowControlX() {
        return px + pw - 14;
    }

    private void drawRow(Draw d, Module m, Setting s, int y, int mx, int my, boolean on) {
        boolean hov = Paint.in(mx, my, cx + 8, y, cw - 16, ROW_H - 2);
        float h = anim.to("row" + m.id + s.id, hov ? 1f : 0f, 16f);
        if (h > 0.01f) Paint.round(d, cx + 8, y, cw - 16, ROW_H - 2, 4, Paint.alpha(0xFFFFFFFF, 0.04f * h));
        int lc = on ? Theme.TEXT : Theme.DIM;
        d.text(s.name, cx + 14, y + 7, lc, false);
        int right = rowControlX();
        switch (s.type) {
            case BOOL: {
                boolean v = Cfg.flag(m.id, s.id);
                float t = anim.to("set" + m.id + s.id, v ? 1f : 0f, 14f);
                Paint.toggle(d, right - 22, y + 5, 22, 11, t, hov);
                break;
            }
            case SLIDER: {
                double v = Cfg.num(m.id, s.id);
                float t = (float) ((v - s.min) / (s.max - s.min));
                int tw = 96, tx = right - tw - 4;
                Paint.slider(d, tx, y + 6, tw, t, dragging == s);
                String val = s.format(v);
                d.text(val, tx - 8 - d.textWidth(val), y + 7, Theme.ACCENT, false);
                break;
            }
            case CHOICE: {
                int v = Cfg.integer(m.id, s.id);
                int bw = 104, bx = right - bw;
                Paint.round(d, bx, y + 3, bw, 16, 4, 0xFF0F131B);
                Paint.outline(d, bx, y + 3, bw, 16, 4, 0x22FFFFFF);
                boolean lh = Paint.in(mx, my, bx, y + 3, 16, 16), rh = Paint.in(mx, my, bx + bw - 16, y + 3, 16, 16);
                d.text("‹", bx + 6, y + 7, lh ? Theme.ACCENT : Theme.DIM, false);
                d.text("›", bx + bw - 10, y + 7, rh ? Theme.ACCENT : Theme.DIM, false);
                String label = s.choices[Math.max(0, Math.min(s.choices.length - 1, v))];
                Paint.centered(d, Paint.fit(d, label, bw - 30), bx + bw / 2, y + 7, Theme.TEXT, false);
                break;
            }
            case COLOR: {
                int v = Cfg.integer(m.id, s.id);
                int n = Setting.COLORS.length, sz = 10, gap = 3;
                int sx = right - n * (sz + gap) + gap;
                for (int i = 0; i < n; i++) {
                    int x = sx + i * (sz + gap);
                    int col = Setting.colorOf(i, i * 40);
                    if (i == Setting.RAINBOW) {
                        for (int k = 0; k < sz; k++) d.rect(x, y + 6 + k, x + sz, y + 7 + k, Setting.rainbow(k * 30));
                    } else {
                        Paint.round(d, x, y + 6, sz, sz, 2, col);
                    }
                    if (i == v) Paint.outline(d, x - 2, y + 4, sz + 4, sz + 4, 3, Theme.TEXT);
                    else if (Paint.in(mx, my, x, y + 6, sz, sz)) Paint.outline(d, x - 1, y + 5, sz + 2, sz + 2, 2, 0x80FFFFFF);
                }
                break;
            }
        }
    }

    /* ======================================================================
     * 입력
     * ==================================================================== */

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // 검색창
        int sw = Math.min(124, cw / 2 - 10), sx = px + pw - 12 - sw, sy = py + 9;
        if (page == null && Paint.in(mx, my, sx, sy, sw, 16)) {
            searchFocus = true;
            return true;
        }
        searchFocus = false;

        // 왼쪽 분류
        int y = py + 42;
        for (Category c : Category.values()) {
            if (Paint.in(mx, my, px + 6, y, sbw - 12, 18)) {
                cat = c;
                search = "";
                page = null;
                scrollTarget = 0;
                anim.set("scroll", 0);
                return true;
            }
            y += 20;
        }
        int by = py + ph - 48;
        if (Paint.in(mx, my, px + 8, by, sbw - 16, 18)) {
            go(new HudEditUi());
            return true;
        }
        if (Paint.in(mx, my, px + 8, by + 22, sbw - 16, 18) && Damoon.platform.hasCapes()) {
            Cfg.save();
            Damoon.platform.capes(self);
            return true;
        }

        if (page == null) return clickGrid(mx, my, button);
        return clickPage(mx, my, button);
    }

    private boolean clickGrid(double mx, double my, int button) {
        if (my < gridTop || my >= gridBottom) return false;
        List<Module> list = list();
        float scroll = anim.get("scroll", 0);
        for (int i = 0; i < list.size(); i++) {
            int x = cx + 10 + (i % cols) * (cardW + GAP);
            int y = gridTop + (i / cols) * (CARD_H + GAP) - Math.round(scroll);
            if (!Paint.in(mx, my, x, y, cardW, CARD_H)) continue;
            Module m = list.get(i);
            int by = y + CARD_H - 15;
            boolean gear = !m.settings().isEmpty() && Paint.in(mx, my, x + 6, by - 2, 40, 13);
            if (button == 1 || gear) {
                openPage(m);
            } else {
                Cfg.toggle(m.id);
            }
            return true;
        }
        return false;
    }

    private void openPage(Module m) {
        page = m;
        pageScrollTarget = 0;
        anim.set("pscroll", 0);
    }

    private boolean clickPage(double mx, double my, int button) {
        Module m = page;
        if (Paint.in(mx, my, cx + 10, py + 9, 54, 16) || button == 1) {
            page = null;
            return true;
        }
        if (Paint.in(mx, my, px + pw - 44, py + 34, 32, 19)) {
            Cfg.toggle(m.id);
            return true;
        }
        int top = pageTop();
        if (my < top || my >= gridBottom) return false;
        int y = top - Math.round(anim.get("pscroll", 0));
        int right = rowControlX();
        for (Setting s : m.settings()) {
            if (my >= y && my < y + ROW_H) {
                switch (s.type) {
                    case BOOL:
                        if (mx > cx + 8) Cfg.set(m.id, s.id, Cfg.flag(m.id, s.id) ? 0 : 1);
                        return true;
                    case SLIDER: {
                        int tw = 96, tx = right - tw - 4;
                        if (mx >= tx - 6 && mx <= tx + tw + 6) {
                            dragging = s;
                            slide(mx);
                        }
                        return true;
                    }
                    case CHOICE: {
                        int bw = 104, bx = right - bw;
                        int v = Cfg.integer(m.id, s.id), n = s.choices.length;
                        if (Paint.in(mx, my, bx, y + 3, bw / 2, 16)) Cfg.set(m.id, s.id, (v - 1 + n) % n);
                        else if (Paint.in(mx, my, bx + bw / 2, y + 3, bw / 2, 16)) Cfg.set(m.id, s.id, (v + 1) % n);
                        return true;
                    }
                    case COLOR: {
                        int n = Setting.COLORS.length, sz = 10, gap = 3;
                        int sx = right - n * (sz + gap) + gap;
                        for (int i = 0; i < n; i++) {
                            if (Paint.in(mx, my, sx + i * (sz + gap) - 1, y + 4, sz + 2, sz + 4)) Cfg.set(m.id, s.id, i);
                        }
                        return true;
                    }
                }
            }
            y += ROW_H;
        }
        if (m.hud && Paint.in(mx, my, cx + 12, y + 6, 110, 18)) {
            go(new HudEditUi());
            return true;
        }
        return false;
    }

    private void slide(double mx) {
        if (page == null || dragging == null) return;
        int tw = 96, tx = rowControlX() - tw - 4;
        double t = Math.max(0, Math.min(1, (mx - tx) / tw));
        double v = dragging.min + t * (dragging.max - dragging.min);
        v = Math.round(v / dragging.step) * dragging.step;
        v = Math.max(dragging.min, Math.min(dragging.max, v));
        if (Math.abs(v - Cfg.num(page.id, dragging.id)) > 1e-9) Cfg.set(page.id, dragging.id, v);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button) {
        if (dragging != null) {
            slide(mx);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging != null) {
            dragging = null;
            Cfg.save();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (page == null) scrollTarget -= amount * 30;
        else pageScrollTarget -= amount * 30;
        return true;
    }

    @Override
    public boolean charTyped(char c) {
        if (page != null || c < 32 || c == 127) return false;
        if (!searchFocus && c == ' ') return false;
        searchFocus = true;
        if (search.length() < 24) search += c;
        scrollTarget = 0;
        return true;
    }

    @Override
    public boolean backspace() {
        if (page == null && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean escape() {
        if (page != null) {
            page = null;
            return true;
        }
        if (!search.isEmpty() || searchFocus) {
            search = "";
            searchFocus = false;
            return true;
        }
        close();
        return true;
    }

    @Override
    protected void onClose() {
        Cfg.save();
    }
}
