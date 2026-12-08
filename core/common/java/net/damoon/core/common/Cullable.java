package net.damoon.core.common;

/**
 * 다문 최적화: 엔티티·블록 엔티티에 믹스인으로 붙는 '가려짐' 표시.
 * 가려짐 계산 스레드가 쓰고, 그리는 쪽(메인 스레드)이 읽음.
 */
public interface Cullable {
    boolean damoon$hidden();

    void damoon$setHidden(boolean hidden);
}
