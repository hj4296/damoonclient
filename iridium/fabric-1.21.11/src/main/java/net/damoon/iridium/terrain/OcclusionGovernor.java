package net.damoon.iridium.terrain;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.damoon.iridium.IridiumConfig;

/**
 * 가려진 지형 숨기기(가림 컬링)를 "이 컴퓨터에서 실제로 빨라질 때만" 쓰도록 자동으로 고릅니다 (렌더 스레드 전용).
 *
 * 가림 계산은 CPU에서 프레임마다 1~3ms를 씁니다. 그래픽 카드가 느린 컴퓨터(내장 그래픽·소프트웨어 렌더러)에서는
 * 가려진 지형을 안 그려서 아끼는 시간이 훨씬 커서 FPS가 오르지만, 빠른 그래픽 카드에서는 어차피 가려진 지형을
 * 금방 그리기 때문에 계산 시간만큼 FPS가 떨어집니다. 그래서 몇 초마다 짧게 켬/끔을 번갈아 프레임 시간을 재고,
 * 더 빠른 쪽을 다음 시험 때까지 씁니다.
 *
 * 프레임 시간 = 한 프레임 시작부터 다음 프레임 시작까지에서 FPS 제한으로 쉰 시간을 뺀 것.
 * 그래픽 카드를 기다리는 시간(화면 넘기기)은 포함되므로 그래픽 카드 쪽 비용도 함께 잡힙니다.
 * 화면은 켬/끔 어느 쪽이든 똑같습니다.
 */
public final class OcclusionGovernor {
    private OcclusionGovernor() {}

    /** 켬/끔을 번갈아 재는 칸 수 */
    private static final int WINDOWS = 8;
    /** 모드를 바꾼 직후 이 프레임 수만큼은 재지 않음 (그래픽 카드가 한두 프레임 늦게 따라옴) */
    private static final int SKIP = 2;
    /** 월드에 들어와서 첫 시험까지, 그리고 결정 후 다음 시험까지 */
    private static final long FIRST_NS = 3_000_000_000L, HOLD_MIN_NS = 20_000_000_000L, HOLD_MAX_NS = 120_000_000_000L;
    /** 켬이 이만큼 이상 빨라야 켬 (비슷하면 CPU를 덜 쓰는 끔) */
    private static final double MARGIN = 0.97;

    private static boolean useOn = true, testing, lastMode = true;
    private static int window, framesInWindow, windowFrames = 10, sinceSwitch;
    private static long nextTest, lastStart, sleepNs, holdNs = HOLD_MIN_NS;
    private static final LongArrayList[] SAMPLES = {new LongArrayList(), new LongArrayList()};

    /** 통계: 마지막 시험의 프레임 시간 중앙값 (나노초), 결정 횟수 */
    public static long lastOnNs, lastOffNs;
    public static int decisions, decisionsOn;

    /** FPS 제한으로 쉰 시간 (LimitFpsMixin) */
    public static void addSleep(long ns) {
        sleepNs += ns;
    }

    /** 지금 쓰는 결정 (시험 중이 아닐 때 기준) */
    public static boolean decidedOn() {
        return useOn;
    }

    /**
     * 프레임마다 한 번 (가림 계산 직전): 이번 프레임에 가림 컬링을 쓸지.
     * @param wanted 설정·게임 상태로 보아 가림 컬링을 쓸 수 있는지
     */
    public static boolean frame(boolean wanted) {
        long now = System.nanoTime();
        long busy = lastStart == 0 ? -1 : now - lastStart - sleepNs;
        lastStart = now;
        sleepNs = 0;
        if (!wanted || !IridiumConfig.INSTANCE.terrainOcclusionAuto) {
            testing = false;
            nextTest = now + FIRST_NS;
            return wanted;
        }
        // 지난 프레임 시간을 그 프레임이 쓴 모드 쪽에 넣음 (1초 넘게 걸린 프레임은 일시정지 등이라 버림)
        if (testing && sinceSwitch >= SKIP && busy > 0 && busy < 1_000_000_000L) SAMPLES[lastMode ? 1 : 0].add(busy);
        boolean mode;
        if (!testing) {
            if (nextTest == 0) nextTest = now + FIRST_NS;
            if (now >= nextTest) {
                testing = true;
                window = 0;
                framesInWindow = 0;
                SAMPLES[0].clear();
                SAMPLES[1].clear();
                mode = !useOn; // 지금과 반대 모드부터
            } else {
                mode = useOn;
            }
        } else {
            mode = lastMode;
            if (++framesInWindow >= windowFrames) {
                framesInWindow = 0;
                if (++window >= WINDOWS) {
                    decide(now);
                    mode = useOn;
                } else {
                    mode = !lastMode;
                }
            }
        }
        sinceSwitch = mode == lastMode ? sinceSwitch + 1 : 0;
        lastMode = mode;
        return mode;
    }

    private static void decide(long now) {
        testing = false;
        nextTest = now + holdNs;
        if (SAMPLES[0].size() < 3 || SAMPLES[1].size() < 3) return; // 잴 수 없었으면 지금 결정 유지
        long off = median(SAMPLES[0]), on = median(SAMPLES[1]);
        lastOnNs = on;
        lastOffNs = off;
        boolean was = useOn;
        useOn = on < off * MARGIN;
        // 같은 결정이 이어지면 다음 시험까지 점점 길게 (시험하는 동안의 손해를 줄임), 바뀌면 다시 짧게
        holdNs = decisions > 0 && was == useOn ? Math.min(HOLD_MAX_NS, holdNs * 2) : HOLD_MIN_NS;
        nextTest = now + holdNs;
        decisions++;
        if (useOn) decisionsOn++;
        // 한 칸이 0.25초쯤 되게 (6~60 프레임)
        long frame = Math.max(1, Math.min(on, off));
        windowFrames = (int) Math.max(6, Math.min(60, 250_000_000L / frame));
    }

    private static long median(LongArrayList l) {
        long[] a = l.toLongArray();
        java.util.Arrays.sort(a);
        return a[a.length / 2];
    }
}
