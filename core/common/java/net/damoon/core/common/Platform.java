package net.damoon.core.common;

import net.damoon.core.common.ui.Ui;

import java.io.File;

/** 버전마다 다른 화면 전환·게임 설정 */
public interface Platform {
    File configDir();

    /** 예: 1.8.9, 1.21.1, 1.21.11 */
    String mcVersion();

    void log(String message, Throwable error);

    /** 공통 화면을 띄움. 부모는 ui.parent */
    void open(Ui ui);

    /** 네이티브 화면으로 전환 (null = 게임으로) */
    void setScreen(Object nativeScreen);

    Object currentScreen();

    void singleplayer(Object parent);

    void multiplayer(Object parent);

    void options(Object parent);

    void quit();

    /** "모든 망토" 모드가 있는지 */
    boolean hasCapes();

    void capes(Object parent);

    /** FPS 부스트 설정을 게임 옵션에 적용 (on=false 면 원래대로) */
    void applyFpsBoost(boolean on);

    /** 이 모드(모드 아이디)가 설치되어 있는지 */
    boolean hasMod(String id);

    /** 청크 모양을 다시 만듦 (블록 면을 그리는 방식이 바뀌었을 때). 월드가 없으면 아무것도 안 함 */
    void reloadChunks();
}
