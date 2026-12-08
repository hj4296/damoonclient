package net.damoon.core.common.ui;

import java.util.HashMap;
import java.util.Map;

/** 프레임 속도와 상관없이 부드럽게 움직이는 값들 */
public final class Anim {
    private final Map<String, Float> values = new HashMap<String, Float>();
    private long last = System.nanoTime();
    private float dt = 0.016f;

    /** 프레임마다 한 번 */
    public void frame() {
        long now = System.nanoTime();
        dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
    }

    /** key 의 값을 target 쪽으로 (speed: 1초에 얼마나 빨리) */
    public float to(String key, float target, float speed) {
        Float cur = values.get(key);
        float v = cur == null ? target : cur;
        float k = 1f - (float) Math.exp(-speed * dt);
        v += (target - v) * k;
        if (Math.abs(target - v) < 0.002f) v = target;
        values.put(key, v);
        return v;
    }

    public float get(String key, float def) {
        Float v = values.get(key);
        return v == null ? def : v;
    }

    public void set(String key, float v) {
        values.put(key, v);
    }

    public static float easeOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }
}
