package net.damoon.core.common;

import java.util.ArrayList;
import java.util.List;

/**
 * 다문 최적화: 가려진 것 숨기기.
 * 따로 도는 스레드가 카메라에서 엔티티·블록 엔티티의 가운데와 꼭짓점까지 블록 사이로 광선을 쏴서,
 * 모든 광선이 꽉 찬 블록에 막히면 '가려짐' 표시를 함. 그리는 쪽은 표시만 보고 건너뜀.
 * 메인 스레드는 틱마다 대상 목록을, 프레임마다 카메라 위치를 넘겨 줌.
 */
public final class Occlusion {
    /** 꽉 찬(빛·시야를 막는) 블록인지. 다른 스레드에서 불림: 예외가 나면 '보임' 으로 침 */
    public interface Blocks {
        boolean opaque(int x, int y, int z);
    }

    private static final class Target {
        final Cullable obj;
        final double x0, y0, z0, x1, y1, z1;

        Target(Cullable obj, double x0, double y0, double z0, double x1, double y1, double z1) {
            this.obj = obj;
            this.x0 = x0; this.y0 = y0; this.z0 = z0;
            this.x1 = x1; this.y1 = y1; this.z1 = z1;
        }
    }

    private static final double MAX_DIST2 = 160 * 160;

    private static volatile Target[] targets = new Target[0];
    private static volatile Blocks blocks;
    private static volatile double camX, camY, camZ;
    private static volatile boolean hasCamera;
    private static final List<Target> building = new ArrayList<Target>();
    private static Thread thread;

    /** 마지막으로 한 바퀴 계산하는 데 걸린 시간 (밀리초, 확인용) */
    public static volatile long lastPassMs;

    private Occlusion() {}

    /** 메인 스레드, 프레임마다: 카메라(눈) 위치 */
    public static void camera(double x, double y, double z) {
        camX = x;
        camY = y;
        camZ = z;
        hasCamera = true;
    }

    /** 메인 스레드, 틱마다: 대상 목록 만들기 시작 */
    public static void begin() {
        building.clear();
    }

    public static void add(Object o, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (o instanceof Cullable) building.add(new Target((Cullable) o, x0, y0, z0, x1, y1, z1));
    }

    /** 메인 스레드, 틱마다: 목록을 계산 스레드에 넘김 */
    public static void commit(Blocks b) {
        targets = building.toArray(new Target[0]);
        building.clear();
        blocks = b;
        if (thread == null) {
            thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    loop();
                }
            }, "Damoon Occlusion");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            thread.start();
        }
    }

    /** 월드를 나가면 목록을 비움 (엔티티를 붙잡아 두지 않게) */
    public static void clear() {
        targets = new Target[0];
        blocks = null;
        hasCamera = false;
    }

    private static void loop() {
        while (true) {
            long start = System.nanoTime();
            try {
                Target[] ts = targets;
                Blocks b = blocks;
                if (Perf.occlusion && b != null && hasCamera && ts.length > 0) pass(b, ts);
            } catch (Throwable ignored) {
                // 다음 바퀴에 다시 계산
            }
            long took = (System.nanoTime() - start) / 1000000L;
            lastPassMs = took;
            try {
                // 1초에 최대 약 40번 (계산이 오래 걸리면 쉬는 시간을 줄임)
                Thread.sleep(Math.max(4, 25 - took));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static void pass(Blocks b, Target[] ts) {
        double cx = camX, cy = camY, cz = camZ;
        boolean camInside;
        try {
            camInside = b.opaque(floor(cx), floor(cy), floor(cz));
        } catch (Throwable t) {
            camInside = true;
        }
        for (Target t : ts) {
            boolean hidden = false;
            if (!camInside) {
                try {
                    hidden = !visible(b, t, cx, cy, cz);
                } catch (Throwable e) {
                    hidden = false;
                }
            }
            if (t.obj.damoon$hidden() != hidden) t.obj.damoon$setHidden(hidden);
        }
    }

    private static boolean visible(Blocks b, Target t, double cx, double cy, double cz) {
        // 상자 안이나 바로 옆이면 보임
        double m = 1.5;
        if (cx > t.x0 - m && cx < t.x1 + m && cy > t.y0 - m && cy < t.y1 + m && cz > t.z0 - m && cz < t.z1 + m) return true;
        double mx = (t.x0 + t.x1) / 2, my = (t.y0 + t.y1) / 2, mz = (t.z0 + t.z1) / 2;
        double dx = mx - cx, dy = my - cy, dz = mz - cz;
        if (dx * dx + dy * dy + dz * dz > MAX_DIST2) return true;
        if (ray(b, cx, cy, cz, mx, my, mz)) return true;
        // 꼭짓점 8개 (살짝 안쪽)
        double e = 0.05;
        double ax = t.x0 + e, bx = t.x1 - e, ay = t.y0 + e, by = t.y1 - e, az = t.z0 + e, bz = t.z1 - e;
        return ray(b, cx, cy, cz, ax, by, az) || ray(b, cx, cy, cz, bx, by, bz)
                || ray(b, cx, cy, cz, bx, by, az) || ray(b, cx, cy, cz, ax, by, bz)
                || ray(b, cx, cy, cz, ax, ay, az) || ray(b, cx, cy, cz, bx, ay, bz)
                || ray(b, cx, cy, cz, bx, ay, az) || ray(b, cx, cy, cz, ax, ay, bz);
    }

    /** 칸 단위 광선 (DDA): 끝 칸에 닿기 전에 꽉 찬 블록을 만나면 false */
    static boolean ray(Blocks b, double sx, double sy, double sz, double ex, double ey, double ez) {
        int x = floor(sx), y = floor(sy), z = floor(sz);
        int tx = floor(ex), ty = floor(ey), tz = floor(ez);
        int steps = Math.abs(tx - x) + Math.abs(ty - y) + Math.abs(tz - z);
        if (steps == 0) return true;
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double inf = Double.POSITIVE_INFINITY;
        double tDx = stepX != 0 ? Math.abs(1 / dx) : inf, tDy = stepY != 0 ? Math.abs(1 / dy) : inf, tDz = stepZ != 0 ? Math.abs(1 / dz) : inf;
        double tMx = stepX > 0 ? (x + 1 - sx) * tDx : stepX < 0 ? (sx - x) * tDx : inf;
        double tMy = stepY > 0 ? (y + 1 - sy) * tDy : stepY < 0 ? (sy - y) * tDy : inf;
        double tMz = stepZ > 0 ? (z + 1 - sz) * tDz : stepZ < 0 ? (sz - z) * tDz : inf;
        for (int i = 0; i < steps; i++) {
            if (tMx < tMy && tMx < tMz) {
                x += stepX;
                tMx += tDx;
            } else if (tMy < tMz) {
                y += stepY;
                tMy += tDy;
            } else {
                z += stepZ;
                tMz += tDz;
            }
            if (x == tx && y == ty && z == tz) return true;
            if (b.opaque(x, y, z)) return false;
        }
        return true;
    }

    static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /** 보이는지 (계산 스레드가 정한 표시) */
    public static boolean hidden(Object o) {
        return Perf.occlusion && o instanceof Cullable && ((Cullable) o).damoon$hidden();
    }
}
