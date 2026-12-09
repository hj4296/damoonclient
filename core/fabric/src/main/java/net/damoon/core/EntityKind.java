package net.damoon.core;

/** 엔티티마다 Culling.kind 결과를 틱마다 한 번만 계산해 두는 자리 (EntityMixin 이 붙임) */
public interface EntityKind {
    /** 이번 틱에 계산해 둔 값, 없으면 Integer.MIN_VALUE */
    int damoon$cachedKind(int tick);

    void damoon$storeKind(int tick, int kind);
}
