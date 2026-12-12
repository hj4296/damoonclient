package net.damoon.iridium.test;

/** 테스트 전용: 바로 전 프레임에 실제로 그린 엔티티·블록 엔티티 수 */
public final class TestCounters {
    private TestCounters() {}
    public static volatile int entities;
    public static volatile int blockEntities;
}
