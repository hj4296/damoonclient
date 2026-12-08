package net.damoon.core.common.hud;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Draw;
import net.damoon.core.common.Game;
import net.damoon.core.common.Setting;
import net.damoon.core.common.ui.Paint;

/** 화면에 그리는 HUD 요소 하나 (위치·크기는 HUD 편집에서 바꿈) */
public abstract class HudElement {
    public final String id;

    protected HudElement(String id) {
        this.id = id;
    }

    /** 배율 적용 전 크기 */
    public abstract int w(Draw d, Game g, boolean preview);

    public abstract int h(Draw d, Game g, boolean preview);

    /** 기본 위치 (배율 적용 후 크기 sw, sh 를 받아 왼쪽 위 좌표) */
    public abstract int[] defaultPos(int screenW, int screenH, int w, int h);

    /** (0,0) 에 그림. 배율은 밖에서 적용 */
    public abstract void draw(Draw d, Game g, boolean preview);

    /** 보여 줄 내용이 있는지 (포션이 없을 때 등). 편집 화면에서는 항상 보임 */
    public boolean visible(Game g, boolean preview) {
        return true;
    }

    /* ---------- 스타일 (모든 HUD 공통 설정) ---------- */

    public float scale() {
        return (float) Cfg.num(id, "scale");
    }

    protected boolean background() {
        return Cfg.flag(id, "background");
    }

    protected int color(int offset) {
        return Setting.colorOf(Cfg.integer(id, "color"), offset);
    }

    /** 기본 상자: 반투명 배경 + 왼쪽 금색 줄 */
    protected void box(Draw d, int w, int h) {
        if (!background()) return;
        Paint.round(d, 0, 0, w, h, 3, 0x9A0A0D14);
        d.rect(0, 2, 2, h - 2, Hud.accent(id));
    }
}
