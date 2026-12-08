package net.damoon.core.common.ui;

import net.damoon.core.common.Damoon;
import net.damoon.core.common.Draw;

/** 세 버전이 같이 쓰는 화면. 버전별 코드가 네이티브 화면으로 감싸서 띄움 */
public abstract class Ui {
    /** 닫으면 돌아갈 네이티브 화면 (null = 게임) */
    public Object parent;
    /** 이 화면을 감싼 네이티브 화면 (자식 화면의 부모로 씀) */
    public Object self;
    public int width, height;
    protected final Anim anim = new Anim();
    protected long openedAt = System.currentTimeMillis();

    /** 처음 열 때와 창 크기가 바뀔 때 */
    public void resize(int w, int h) {
        this.width = w;
        this.height = h;
    }

    public abstract void render(Draw d, int mx, int my, float partial);

    public boolean mouseClicked(double mx, double my, int button) {
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button) {
        return false;
    }

    /** amount &gt; 0 = 위로 */
    public boolean mouseScrolled(double mx, double my, double amount) {
        return false;
    }

    public boolean charTyped(char c) {
        return false;
    }

    public boolean backspace() {
        return false;
    }

    /** ESC 를 눌렀을 때. true = 처리함 */
    public boolean escape() {
        close();
        return true;
    }

    public void close() {
        onClose();
        Damoon.platform.setScreen(parent);
    }

    protected void onClose() {}

    /** 다른 공통 화면으로 (지금 화면이 부모) */
    protected void go(Ui next) {
        Damoon.open(next, self);
    }

    public boolean pausesGame() {
        return false;
    }

    /** 첫 화면처럼 월드가 없는 곳에서 쓰이는지 (배경을 직접 그림) */
    public boolean closeOnEsc() {
        return true;
    }

    /** 열린 뒤 지난 시간으로 0~1 */
    protected float opening(float ms) {
        return Anim.easeOut((System.currentTimeMillis() - openedAt) / ms);
    }
}
