package net.damoon.iridium.cull;

/** 엔티티·블록 엔티티에 붙는 "가려짐" 표시 (계산 스레드가 쓰고 렌더 스레드가 읽음) */
public interface Cullable {
    boolean iridium$hidden();

    /** 표시를 마지막으로 계산한 틱 (목록에서 빠진 것은 곧 다시 보이게) */
    int iridium$cullTick();

    void iridium$setCull(boolean hidden, int tick);
}
