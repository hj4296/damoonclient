package net.damoon.core.common;

/** 이동 속도 등 틱마다 모으는 값 */
public final class Stats {
    private static final double[] SPEEDS = new double[10];
    private static int idx;
    private static double lastX = Double.NaN, lastZ;
    private static double speed;

    private Stats() {}

    static void tick(Game g) {
        if (!g.inWorld()) {
            lastX = Double.NaN;
            speed = 0;
            return;
        }
        double x = g.x(), z = g.z();
        if (!Double.isNaN(lastX)) {
            double d = Math.sqrt((x - lastX) * (x - lastX) + (z - lastZ) * (z - lastZ));
            if (d > 10) d = 0; // 순간이동은 빼기
            SPEEDS[idx++ % SPEEDS.length] = d * 20;
            double sum = 0;
            for (double s : SPEEDS) sum += s;
            speed = sum / SPEEDS.length;
        }
        lastX = x;
        lastZ = z;
    }

    /** 초당 블록 */
    public static double speed() {
        return speed;
    }
}
