package net.damoon.core.common.ui;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Draw;
import net.damoon.core.common.Game;
import net.damoon.core.common.Module;
import net.damoon.core.common.Modules;
import net.damoon.core.common.hud.Hud;
import net.damoon.core.common.hud.HudElement;

import java.util.ArrayList;
import java.util.List;

/** HUD 편집: 끌어서 옮기기, 휠로 크기, 오른쪽 클릭으로 그 모드 설정 */
public class HudEditUi extends Ui {
    private static final int SNAP = 4;

    private HudElement drag;
    private int offX, offY;
    private int guideX = -1, guideY = -1;
    private HudElement hover;
    private String toast;
    private long toastAt;

    private static final String[] BUTTONS = {"모드 설정", "기본 위치로", "완료"};
    private static final String[][] BUTTON_ICONS = {Icons.GEAR, Icons.RESET, Icons.STAR};

    private List<HudElement> shown(Game g) {
        List<HudElement> out = new ArrayList<HudElement>();
        for (HudElement e : Hud.elements()) if (Cfg.on(e.id)) out.add(e);
        return out;
    }

    private int barW() {
        return 3 * 86 + 2 * 6;
    }

    private int barX() {
        return (width - barW()) / 2;
    }

    private int barY() {
        return height - 30;
    }

    @Override
    public void render(Draw d, int mx, int my, float partial) {
        anim.frame();
        lastDraw = d;
        Hud.editingUntil = System.currentTimeMillis() + 250;
        Game g = Damoon.game;
        boolean world = g != null && g.inWorld();
        float open = opening(220);
        if (world) {
            d.rect(0, 0, width, height, Paint.alpha(0x60000000, open));
        } else {
            d.gradient(0, 0, width, height, 0xFF20304A, 0xFF4A6A3A);
        }
        // 격자
        for (int x = 0; x < width; x += 20) d.rect(x, 0, x + 1, height, 0x0CFFFFFF);
        for (int y = 0; y < height; y += 20) d.rect(0, y, width, y + 1, 0x0CFFFFFF);
        d.rect(width / 2, 0, width / 2 + 1, height, 0x18FFFFFF);
        d.rect(0, height / 2, width, height / 2 + 1, 0x18FFFFFF);

        if (guideX >= 0) d.rect(guideX, 0, guideX + 1, height, Theme.ACCENT);
        if (guideY >= 0) d.rect(0, guideY, width, guideY + 1, Theme.ACCENT);

        hover = null;
        List<HudElement> list = g == null ? new ArrayList<HudElement>() : shown(g);
        for (HudElement e : list) {
            int[] b = Hud.bounds(d, g, e, true);
            if (drag == null && Paint.in(mx, my, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4) && my < barY() - 4) hover = e;
        }
        for (HudElement e : list) {
            int[] b = Hud.drawAt(d, g, e, true);
            boolean sel = e == drag || e == hover;
            float h = anim.to("h" + e.id, sel ? 1f : 0f, 18f);
            d.rect(b[0] - 2, b[1] - 2, b[0] + b[2] + 2, b[1] + b[3] + 2, Paint.alpha(0xFFFFFFFF, 0.04f + 0.06f * h));
            Paint.outline(d, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4, 2, Paint.mix(0x40FFFFFF, Theme.ACCENT, h));
            if (h > 0.05f) {
                Module m = Modules.get(e.id);
                String label = (m == null ? e.id : m.name) + "  " + Math.round(e.scale() * 100) + "%";
                int lw = d.textWidth(label) + 8;
                int ly = b[1] - 15 < 0 ? b[1] + b[3] + 4 : b[1] - 15;
                int lx = Math.max(0, Math.min(width - lw, b[0] - 2));
                Paint.round(d, lx, ly, lw, 12, 3, Paint.alpha(0xF0101520, h));
                d.text(label, lx + 4, ly + 2, Paint.alpha(Theme.ACCENT, h), false);
            }
        }
        if (list.isEmpty()) {
            Paint.centered(d, "켜진 HUD 모드가 없어요. '모드 설정'에서 켜 보세요.", width / 2, height / 2 - 20, Theme.TEXT, true);
        }

        // 위 안내
        String tip = "끌어서 옮기기  ·  휠로 크기 바꾸기  ·  오른쪽 클릭으로 설정";
        int tw = d.textWidth(tip) + 16;
        Paint.round(d, (width - tw) / 2, 6, tw, 16, 5, 0xC0101520);
        Paint.centered(d, tip, width / 2, 10, Theme.DIM, false);

        // 아래 도구 막대
        int bx = barX(), by = barY();
        Paint.shadow(d, bx - 6, by - 6, barW() + 12, 30, 7, 5, 120);
        Paint.round(d, bx - 6, by - 6, barW() + 12, 30, 7, 0xF0121620);
        Paint.outline(d, bx - 6, by - 6, barW() + 12, 30, 7, 0x22FFFFFF);
        for (int i = 0; i < 3; i++) {
            int x = bx + i * 92;
            boolean hh = Paint.in(mx, my, x, by, 86, 18);
            Paint.button(d, x, by, 86, 18, BUTTONS[i], BUTTON_ICONS[i], anim.to("b" + i, hh ? 1f : 0f, 16f), i == 2, true);
        }

        if (toast != null) {
            float a = 1f - Math.max(0f, (System.currentTimeMillis() - toastAt - 1200) / 400f);
            if (a <= 0) {
                toast = null;
            } else {
                int w = d.textWidth(toast) + 16;
                Paint.round(d, (width - w) / 2, by - 30, w, 16, 5, Paint.alpha(0xF0101520, a));
                Paint.centered(d, toast, width / 2, by - 26, Paint.alpha(Theme.GOOD, a), false);
            }
        }
    }

    private HudElement at(double mx, double my) {
        Game g = Damoon.game;
        if (g == null) return null;
        List<HudElement> list = shown(g);
        Draw d = lastDraw;
        if (d == null) return null;
        for (int i = list.size() - 1; i >= 0; i--) {
            int[] b = Hud.bounds(d, g, list.get(i), true);
            if (Paint.in(mx, my, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4)) return list.get(i);
        }
        return null;
    }

    /** 마우스 처리 때 크기 계산에 쓰는 마지막 그리기 도구 */
    private Draw lastDraw;

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int bx = barX(), by = barY();
        for (int i = 0; i < 3; i++) {
            if (!Paint.in(mx, my, bx + i * 92, by, 86, 18)) continue;
            if (i == 0) go(new MenuUi());
            else if (i == 1) {
                Cfg.resetHud();
                toast("모든 HUD를 기본 위치와 크기로 되돌렸어요");
            } else close();
            return true;
        }
        HudElement e = at(mx, my);
        if (e == null) return false;
        if (button == 1) {
            go(new MenuUi(Modules.get(e.id)));
            return true;
        }
        int[] b = Hud.bounds(lastDraw, Damoon.game, e, true);
        drag = e;
        offX = (int) mx - b[0];
        offY = (int) my - b[1];
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button) {
        if (drag == null || lastDraw == null) return false;
        int[] b = Hud.bounds(lastDraw, Damoon.game, drag, true);
        int w = b[2], h = b[3];
        int x = (int) mx - offX, y = (int) my - offY;
        guideX = -1;
        guideY = -1;
        // 가운데·가장자리에 붙이기
        if (Math.abs(x + w / 2 - width / 2) <= SNAP) { x = width / 2 - w / 2; guideX = width / 2; }
        else if (Math.abs(x) <= SNAP) x = 0;
        else if (Math.abs(x + w - width) <= SNAP) x = width - w;
        if (Math.abs(y + h / 2 - height / 2) <= SNAP) { y = height / 2 - h / 2; guideY = height / 2; }
        else if (Math.abs(y) <= SNAP) y = 0;
        else if (Math.abs(y + h - height) <= SNAP) y = height - h;
        // 다른 요소 가장자리에 맞추기
        for (HudElement o : shown(Damoon.game)) {
            if (o == drag) continue;
            int[] ob = Hud.bounds(lastDraw, Damoon.game, o, true);
            if (guideX < 0) {
                if (Math.abs(x - ob[0]) <= SNAP) { x = ob[0]; guideX = x; }
                else if (Math.abs(x + w - ob[0] - ob[2]) <= SNAP) { x = ob[0] + ob[2] - w; guideX = ob[0] + ob[2]; }
            }
            if (guideY < 0) {
                if (Math.abs(y - (ob[1] + ob[3] + 2)) <= SNAP) { y = ob[1] + ob[3] + 2; guideY = y - 1; }
                else if (Math.abs(y + h + 2 - ob[1]) <= SNAP) { y = ob[1] - h - 2; guideY = ob[1] - 1; }
            }
        }
        x = Math.max(0, Math.min(width - w, x));
        y = Math.max(0, Math.min(height - h, y));
        Cfg.setPos(drag.id, x, y);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (drag == null) return false;
        drag = null;
        guideX = guideY = -1;
        Cfg.save();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        HudElement e = drag != null ? drag : at(mx, my);
        if (e == null) return false;
        double s = e.scale() + (amount > 0 ? 0.1 : -0.1);
        s = Math.round(Math.max(0.5, Math.min(2.0, s)) * 10) / 10.0;
        // 크기를 바꿔도 가운데가 그대로 있게
        int[] before = Hud.bounds(lastDraw, Damoon.game, e, true);
        Cfg.set(e.id, "scale", s);
        int[] after = Hud.bounds(lastDraw, Damoon.game, e, true);
        if (Cfg.pos(e.id) != null || before[2] != after[2]) {
            int x = before[0] + before[2] / 2 - after[2] / 2, y = before[1] + before[3] / 2 - after[3] / 2;
            Cfg.setPos(e.id, Math.max(0, Math.min(width - after[2], x)), Math.max(0, Math.min(height - after[3], y)));
        }
        return true;
    }

    private void toast(String s) {
        toast = s;
        toastAt = System.currentTimeMillis();
    }

    @Override
    protected void onClose() {
        Hud.editingUntil = 0;
        Cfg.save();
    }
}
