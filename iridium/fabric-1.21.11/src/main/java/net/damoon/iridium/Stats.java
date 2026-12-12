package net.damoon.iridium;

/**
 * 한 프레임 동안 Iridium이 아낀 작업 수. 설정 화면에 실시간으로 보여 줍니다.
 * 렌더 스레드에서만 바뀌므로 동기화가 필요 없습니다.
 */
public final class Stats {
    private Stats() {}

    // 지금 그리고 있는 프레임
    public static int entities;
    public static int blockEntities;
    public static int signTexts;
    public static int particles;

    // 바로 전 프레임 (화면 표시용)
    public static int lastEntities;
    public static int lastBlockEntities;
    public static int lastSignTexts;

    /** 가려짐 계산 스레드가 마지막으로 가려졌다고 표시한 수 */
    public static volatile int occluded;

    /** 지금까지 그린 프레임 수 (FPS 측정용) */
    public static long frames;

    // 파티클은 프레임이 아니라 1초 단위로 집계
    public static int lastParticlesPerSecond;
    private static long particleWindowStart;

    /** 프레임이 시작될 때마다 호출 */
    public static void newFrame() {
        frames++;
        lastEntities = entities;
        lastBlockEntities = blockEntities;
        lastSignTexts = signTexts;
        entities = 0;
        blockEntities = 0;
        signTexts = 0;

        long now = System.nanoTime();
        if (now - particleWindowStart >= 1_000_000_000L) {
            lastParticlesPerSecond = particles;
            particles = 0;
            particleWindowStart = now;
        }
    }
}
