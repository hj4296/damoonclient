package net.damoon.core.common;

import java.lang.ref.WeakReference;

/** 리치·콤보·상대 정보 (버전별 코드가 공격할 때 onAttack 을 부름) */
public final class Combat {
    private static WeakReference<Object> target = new WeakReference<Object>(null);
    private static long targetAt;
    private static double reach = -1;
    private static long reachAt;
    private static WeakReference<Object> pending = new WeakReference<Object>(null);
    private static long pendingAt;
    private static int combo;
    private static long comboAt;
    private static int lastSelfHurt;

    private Combat() {}

    /** 내가 엔티티를 공격함. reach = 눈에서 상대 몸까지 거리 */
    public static void onAttack(Object entity, double reachDistance) {
        long now = System.currentTimeMillis();
        target = new WeakReference<Object>(entity);
        targetAt = now;
        reach = reachDistance;
        reachAt = now;
        pending = new WeakReference<Object>(entity);
        pendingAt = now;
    }

    static void tick(Game g) {
        long now = System.currentTimeMillis();
        Object p = pending.get();
        if (p != null) {
            // 상대가 실제로 맞았으면(빨개짐) 콤보 +1
            if (g.hurtTime(p) >= 8) {
                combo++;
                comboAt = now;
                pending = new WeakReference<Object>(null);
            } else if (now - pendingAt > 450) {
                pending = new WeakReference<Object>(null);
            }
        }
        Object self = g.self();
        if (self != null) {
            int hurt = g.hurtTime(self);
            if (hurt > lastSelfHurt && hurt >= 8) combo = 0; // 내가 맞으면 끊김
            lastSelfHurt = hurt;
        }
        if (now - comboAt > 2500) combo = 0;
    }

    public static int combo() {
        return combo;
    }

    /** 마지막 리치 (3초 지나면 -1) */
    public static double reach() {
        return System.currentTimeMillis() - reachAt > 3000 ? -1 : reach;
    }

    /** 최근(5초 안)에 때린 살아 있는 상대 */
    public static Object target(Game g) {
        Object t = target.get();
        if (t == null || System.currentTimeMillis() - targetAt > 5000 || !g.alive(t)) return null;
        return t;
    }
}
