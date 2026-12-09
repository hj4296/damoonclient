package net.damoon.core;

/** 엔티티마다 Culling 계산 결과를 기억해 두는 자리 (EntityMixin 이 붙임) */
public interface EntityKind {
    /** 이번 틱에 계산해 둔 종류, 없으면 Integer.MIN_VALUE */
    int damoon$cachedKind(int tick);

    void damoon$storeKind(int tick, int kind);

    /** 이름표가 붙었는지 (엔티티마다 20틱에 한 번만 확인. 이름 읽기는 잠금이 있어 비쌈) */
    boolean damoon$named(int tick);
}
