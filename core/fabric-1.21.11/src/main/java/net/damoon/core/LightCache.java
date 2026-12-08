package net.damoon.core;

/** 빠른 그리기 엔진: 틱마다 한 번 계산한 밝기 (엔티티·파티클에 믹스인으로 붙음) */
public interface LightCache {
    int damoon$light();

    int damoon$lightTick();

    void damoon$setLight(int light, int tick);
}
