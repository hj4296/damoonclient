package net.damoon.core.common;

/**
 * 다문 최적화 값 모음. 엔티티·파티클마다 불리는 곳에서 설정 파일을 읽지 않도록
 * 틱마다 한 번 계산해 둔 값을 씀 (모두 거리의 제곱).
 */
public final class Perf {
    public static volatile boolean entities, nametags, particles, blockEntities, bgfps, animtex;
    public static volatile double mobDist2 = 64 * 64, itemDist2 = 32 * 32, playerDist2 = 128 * 128, nametagDist2 = 32 * 32;
    public static volatile int maxParticles = 800;
    public static volatile double particleDist2 = 32 * 32;
    public static volatile double blockEntityDist2 = 48 * 48;
    public static volatile int inactiveFps = 15, menuFps = 60;
    private static final boolean BENCH = Boolean.getBoolean("damoon.bench");
    public static volatile int animEvery = 4;

    /** 성능 측정 중 최적화를 끄고 비교할 때 */
    public static volatile boolean benchOff;

    private Perf() {}

    static void update() {
        boolean off = benchOff;
        entities = !off && Cfg.on("entitydist");
        nametags = entities && Cfg.flag("entitydist", "nametags");
        mobDist2 = sq(Cfg.num("entitydist", "mobs"));
        itemDist2 = sq(Cfg.num("entitydist", "items"));
        playerDist2 = sq(Cfg.num("entitydist", "players"));
        particles = !off && Cfg.on("particles");
        maxParticles = Cfg.integer("particles", "max");
        particleDist2 = sq(Cfg.num("particles", "distance"));
        blockEntities = !off && Cfg.on("blockent");
        blockEntityDist2 = sq(Cfg.num("blockent", "distance"));
        // 백그라운드 FPS 제한은 절전 기능이라 성능 측정 때는 뺌 (가상 화면은 창이 늘 '안 보임' 으로 잡힘)
        bgfps = !off && !BENCH && Cfg.on("bgfps");
        inactiveFps = Cfg.integer("bgfps", "inactive");
        menuFps = Cfg.integer("bgfps", "menu");
        animtex = !off && Cfg.on("animtex") && Modules.get("animtex").available();
        animEvery = Math.max(1, Cfg.integer("animtex", "every"));
    }

    private static double sq(double v) {
        return v * v;
    }

    /** 엔티티 종류: 0 = 몹, 1 = 아이템·경험치 등, 2 = 다른 플레이어 */
    public static boolean cullEntity(int kind, double dist2) {
        if (!entities) return false;
        switch (kind) {
            case 0: return dist2 > mobDist2;
            case 1: return dist2 > itemDist2;
            case 2: return dist2 > playerDist2;
            default: return false;
        }
    }

    public static boolean hideNametag(double dist2) {
        return nametags && dist2 > nametagDist2;
    }

    public static boolean cullParticle(int count, double dist2) {
        return particles && (count >= maxParticles || dist2 > particleDist2);
    }

    public static boolean cullBlockEntity(double dist2) {
        return blockEntities && dist2 > blockEntityDist2;
    }

    /** 원래 FPS 제한에 백그라운드 제한을 적용 */
    public static int fpsLimit(int original, boolean windowActive, boolean inWorld) {
        if (!bgfps) return original;
        if (!windowActive) return Math.min(original, inactiveFps);
        if (!inWorld) return Math.min(original, menuFps);
        return original;
    }
}
