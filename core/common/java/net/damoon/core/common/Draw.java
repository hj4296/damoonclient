package net.damoon.core.common;

/** 버전마다 다른 그리기 기능. 좌표는 모두 GUI 좌표(배율 적용 후) */
public interface Draw {
    int width();

    int height();

    void rect(int x1, int y1, int x2, int y2, int argb);

    /** 위→아래 그라데이션 */
    void gradient(int x1, int y1, int x2, int y2, int top, int bottom);

    void text(String s, int x, int y, int argb, boolean shadow);

    int textWidth(String s);

    void push();

    void translate(float x, float y);

    void scale(float s);

    void pop();

    /** 이 영역 밖은 그리지 않음 (변환 없는 화면 좌표) */
    void scissor(int x1, int y1, int x2, int y2);

    void endScissor();

    /** assets/damoon/textures/gui/&lt;name&gt;.png 전체를 그림 */
    void image(String name, int x, int y, int w, int h);

    /** 아이템 아이콘 (16x16) */
    void item(Object stack, int x, int y);
}
