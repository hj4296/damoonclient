package net.damoon.core.common;

/**
 * 모션 블러 공통 계산: 이전 화면을 이번 화면에 얼마나 남길지.
 * FPS가 높든 낮든 번지는 "시간"이 같도록 프레임 간격으로 보정해요.
 */
public final class Blur {
    private static long last;

    private Blur() {}

    /** 세기(1~10) → 60 FPS 기준 한 프레임에 남기는 비율 */
    public static double base(double strength) {
        double s = Math.max(1, Math.min(10, strength));
        return 0.25 + 0.065 * s;
    }

    /** 프레임 간격(초)에 맞춘 비율. 너무 오래 멈췄다 온 프레임은 섞지 않음 (0) */
    public static float alpha(double strength, double dt) {
        if (!(dt > 0) || dt > 0.25) return 0f;
        double a = Math.pow(base(strength), Math.max(0.0005, dt) * 60.0);
        return (float) Math.min(0.96, a);
    }

    /** 렌더 스레드에서 프레임마다 한 번: 이번 프레임에 섞을 비율 */
    public static float frame() {
        long now = System.nanoTime();
        double dt = last == 0 ? 1 : (now - last) / 1e9;
        last = now;
        return alpha(Cfg.num("motionblur", "strength"), dt);
    }

    /** 처음부터 다시 (꺼졌다 켜질 때·창 크기가 바뀔 때) */
    public static void reset() {
        last = 0;
    }
}
