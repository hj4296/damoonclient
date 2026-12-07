package net.damoon.capes.core;

import java.io.File;

/** 마인크래프트 버전마다 다른 부분. 각 버전 폴더에서 구현합니다. (자바 8 문법만 사용) */
public interface Platform {
    /** 게임 폴더 (.minecraft 또는 인스턴스 폴더) */
    File gameDir();

    /** 로그인한 계정 이름 */
    String userName();

    /** 로그인한 계정 UUID (대시 없는 소문자) */
    String userUuid();

    /**
     * 모장 세션 서버에 "이 serverId로 접속합니다"를 알림 (마인크래프트 서버 접속 때와 같은 방식).
     * 정품 로그인이 아니면 예외가 납니다.
     */
    void joinServer(String serverId) throws Exception;

    /** 메인(렌더) 스레드에서 실행 */
    void runOnMainThread(Runnable task);

    /** PNG를 텍스처로 등록 (메인 스레드에서 호출됨) */
    void registerTexture(String hash, byte[] png) throws Exception;

    void log(String message, Throwable error);
}
