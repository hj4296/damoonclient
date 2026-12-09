package net.damoon.core.common;

/**
 * 렌더 해상도 자동 조절: 월드만 낮은 해상도로 그린 뒤 화면 크기로 늘려 붙임 (HUD·글자·메뉴는 원래 해상도라 또렷함).
 * 그래픽 카드가 힘들어서 FPS가 낮을 때 크게 오르고, 다른 최적화 모드(소듐 등)와 같이 써도 그 위에 더해짐.
 *
 * 자동 조절: 1초마다 FPS를 보고, 목표보다 낮으면 한 단계 낮춤. 낮춰도 FPS가 거의 안 오르면
 * (그래픽 카드가 아니라 CPU가 느린 경우) 괜히 흐리게만 되니 바로 되돌리고 한동안 그대로 둠.
 * FPS가 목표보다 넉넉히 높으면 조금씩 다시 올림.
 */
public final class RenderScale {
    private static final boolean NOSCALE = Boolean.getBoolean("damoon.bench.noscale");
    /** 화면 확인용: 배율을 이 값으로 고정 (예: 0.5) */
    private static final float FORCE = parseForce(System.getProperty("damoon.bench.scale"));
    private static final float DOWN = 0.1f, UP = 0.05f;
    private static final long SECOND = 1_000_000_000L, HOLD = 20 * SECOND;

    private static float scale = 1f;
    private static long windowStart, holdUntil;
    private static int frames;
    private static float fpsBefore;
    private static boolean probing;
    private static Boolean conflict;

    private RenderScale() {}

    /** 쓸 수 있는지 (셰이더 모드나 같은 일을 하는 모드가 있으면 그쪽에 맡김) */
    public static boolean enabled() {
        if (NOSCALE || Perf.benchOff || !Cfg.on("renderscale")) return false;
        if (conflict == null) {
            boolean c = false;
            try {
                c = Damoon.platform != null && (Damoon.platform.hasMod("iris") || Damoon.platform.hasMod("oculus")
                        || Damoon.platform.hasMod("optifabric") || Damoon.platform.hasMod("resolutioncontrol"))
                        // 옵티파인(1.8.9~1.12.2)은 모드 이름으로 안 잡혀서 클래스로 확인 (셰이더가 화면 버퍼를 직접 다룸)
                        || hasClass("optifine.OptiFineClassTransformer") || hasClass("net.optifine.Config");
            } catch (Throwable ignored) {
                // 모르면 없다고 봄
            }
            conflict = c;
        }
        return !conflict;
    }

    /** 월드를 그리기 직전, 프레임마다 한 번: 이번 프레임에 쓸 배율 (1 = 원래 해상도) */
    public static float frame() {
        if (!enabled()) {
            // 성능 측정에서 잠깐 끈 동안은 맞춰 둔 배율을 기억해 둠 (다시 켜면 이어서)
            if (!Perf.benchOff) reset();
            return 1f;
        }
        if (FORCE > 0) return scale = FORCE;
        if (!Cfg.flag("renderscale", "auto")) {
            windowStart = 0;
            scale = clamp((float) (Cfg.num("renderscale", "fixed") / 100.0), 0.25f, 1f);
            return scale;
        }
        long now = System.nanoTime();
        frames++;
        if (windowStart == 0) {
            windowStart = now;
            frames = 0;
            return scale;
        }
        long elapsed = now - windowStart;
        if (elapsed < SECOND) return scale;
        float fps = frames * (float) SECOND / elapsed;
        frames = 0;
        windowStart = now;
        float target = (float) Cfg.num("renderscale", "target");
        float min = clamp((float) (Cfg.num("renderscale", "min") / 100.0), 0.25f, 1f);
        if (probing) {
            probing = false;
            if (fps < fpsBefore * 1.06f) {
                // 낮춰도 거의 안 빨라짐 → 그래픽 카드 탓이 아님. 되돌리고 한동안 그대로
                scale = Math.min(1f, scale + DOWN);
                holdUntil = now + HOLD;
                return scale;
            }
        }
        if (fps < target * 0.92f && scale > min + 0.001f && now >= holdUntil) {
            fpsBefore = fps;
            scale = Math.max(min, scale - DOWN);
            probing = true;
        } else if (fps > target * 1.3f && scale < 1f) {
            scale = Math.min(1f, scale + UP);
        }
        return scale;
    }

    /** 지금 배율 (메뉴·HUD 표시용) */
    public static float current() {
        return enabled() ? scale : 1f;
    }

    /** 배율을 적용한 크기 (8픽셀 단위로 맞춰서 크기가 너무 자주 바뀌지 않게) */
    public static int size(int full, float s) {
        if (s >= 0.999f) return full;
        int v = Math.round(full * s / 8f) * 8;
        return Math.max(8, Math.min(full, v));
    }

    private static void reset() {
        scale = 1f;
        windowStart = 0;
        frames = 0;
        probing = false;
    }

    private static float parseForce(String v) {
        try {
            return v == null ? 0f : clamp(Float.parseFloat(v), 0.25f, 1f);
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name, false, RenderScale.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(hi, v);
    }
}
