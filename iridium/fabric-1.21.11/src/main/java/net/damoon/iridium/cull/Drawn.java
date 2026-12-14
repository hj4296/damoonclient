package net.damoon.iridium.cull;

/** 엔티티를 마지막으로 그리기로 한 프레임 번호와 틱 줄이기 종류 판단 (렌더 스레드에서만 읽고 씀; 클라이언트 틱도 같은 스레드) */
public interface Drawn {
    int iridium$drawnFrame();

    void iridium$setDrawnFrame(int frame);

    /** 0 = 아직 모름, 그 밖의 값은 TickCull이 정함 */
    byte iridium$tickType();

    void iridium$setTickType(byte type);
}
