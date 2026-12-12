package net.damoon.core.common;

/**
 * 다문 최적화 값 모음. 엔티티·파티클마다 불리는 곳에서 설정 파일을 읽지 않도록
 * 틱마다 한 번 계산해 둔 값을 씀 (모두 거리의 제곱).
 */
public final class Perf {
    public static volatile boolean entities, nametags, particles, blockEntities, bgfps, animtex;
    /** 가려진 것 숨기기 (엔티티 / 블록 엔티티), 안 그리는 엔티티 움직임 쉬기, 화면 밖 파티클 안 그리기 */
    public static volatile boolean occlusion, occludeEntities, occludeBlockEntities, tickCull, particleView;
    /** 빠른 그리기 엔진: 엔티티 밝기를 틱마다 한 번만 계산, HUD 사각형 묶어 그리기 */
    public static volatile boolean fastRender;
    /** 틱 번호 (밝기 캐시가 언제 계산됐는지 비교용) */
    public static volatile int tick;
    public static volatile double mobDist2 = 64 * 64, itemDist2 = 32 * 32, playerDist2 = 128 * 128, nametagDist2 = 32 * 32;
    public static volatile int maxParticles = 800;
    public static volatile double particleDist2 = 32 * 32;
    public static volatile double blockEntityDist2 = 48 * 48;
    public static volatile int inactiveFps = 15, menuFps = 60;
    private static final boolean BENCH = Boolean.getBoolean("damoon.bench");
    public static volatile int animEvery = 4;
    /** 나뭇잎 최적화: 다른 나뭇잎에 가려진 나뭇잎 면을 그리지 않음 (청크를 만드는 스레드들이 읽음) */
    public static volatile boolean leaves;
    private static boolean leavesApplied;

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
        // 같은 일을 하는 EntityCulling 모드가 있으면 그쪽에 맡김
        occlusion = !off && Cfg.on("occlusion") && !entityCullingMod();
        occludeEntities = occlusion && Cfg.flag("occlusion", "entities");
        occludeBlockEntities = occlusion && Cfg.flag("occlusion", "blockentities");
        tickCull = !off && Cfg.on("tickcull") && !entityCullingMod();
        particleView = particles && Cfg.flag("particles", "view");
        fastRender = !off && Cfg.on("fastrender");
        tick++;
        animEvery = Math.max(1, Cfg.integer("animtex", "every"));
        // 같은 일을 하는 MoreCulling 모드가 있으면 그쪽에 맡김
        leaves = !off && Cfg.on("leaves") && !moreCullingMod();
        if (leaves != leavesApplied) {
            leavesApplied = leaves;
            // 이미 만든 청크에는 반영이 안 되므로 다시 만들게 함
            try {
                if (Damoon.platform != null) Damoon.platform.reloadChunks();
            } catch (Throwable ignored) {
                // 월드가 아직 없으면 할 일 없음
            }
        }
    }

    private static Boolean moreCulling;

    private static boolean moreCullingMod() {
        if (moreCulling == null) {
            boolean has = false;
            try {
                has = Damoon.platform != null && Damoon.platform.hasMod("moreculling");
            } catch (Throwable ignored) {
                // 모르면 없다고 봄
            }
            moreCulling = has;
        }
        return moreCulling;
    }

    private static Boolean entityCulling;

    private static boolean entityCullingMod() {
        if (entityCulling == null) {
            boolean has = false;
            try {
                has = Damoon.platform != null && Damoon.platform.hasMod("entityculling");
            } catch (Throwable ignored) {
                // 모르면 없다고 봄
            }
            entityCulling = has;
        }
        return entityCulling;
    }

    /** 다른 최적화 모드가 대신하고 있어서 꺼 둔 기능이 있는지 (메뉴 안내용) */
    public static boolean leavesByMod() {
        return moreCullingMod();
    }

    public static boolean replacedByMod() {
        return entityCullingMod();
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

    /**
     * 화면 밖 파티클: 카메라가 보는 방향(fx, fy, fz, 길이 1)과 파티클까지의 방향(dx, dy, dz)으로
     * 카메라 뒤쪽에 있는 것만 건너뜀 (가장자리에서 잘려 보이지 않게 넉넉히 둠)
     */
    public static boolean behindCamera(double dx, double dy, double dz, double fx, double fy, double fz) {
        if (!particleView) return false;
        double dot = dx * fx + dy * fy + dz * fz;
        if (dot >= -1.0) return false;
        double d2 = dx * dx + dy * dy + dz * dz;
        // 뒤로 45도보다 더 뒤에 있을 때만 (시야각이 넓어도 안전)
        return dot * dot > 0.5 * d2;
    }

    public static boolean cullParticle(int count, double dist2) {
        return particles && (count >= maxParticles || dist2 > particleDist2);
    }

    /** 멀리(16블록 넘게) 있는 떨어진 아이템 더미는 모델을 하나만 그림 (빠른 그리기 엔진) */
    public static int itemModels(int original, double dist2) {
        return fastRender && original > 1 && dist2 > 16 * 16 ? 1 : original;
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
