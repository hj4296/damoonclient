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
    /** 차이가 이만큼 확실하면 시험을 일찍 끝내고(4칸 뒤), 다음 시험까지 가장 길게 기다림 */
    private static final double CLEAR_SLOW = 1.3, CLEAR_FAST = 0.75, EARLY_SLOW = 1.6, EARLY_FAST = 0.6;

    private static boolean useOn = true, testing, lastMode = true;
    private static int window, framesInWindow, windowFrames = 10, sinceSwitch;
    private static long nextTest, lastStart, sleepNs, holdNs = HOLD_MIN_NS, decidedAt;
    /** 결정할 때 쓰기로 한 쪽의 프레임 시간, 그 뒤 프레임 시간의 이동 평균 (장면이 크게 바뀌면 일찍 다시 시험) */
    private static double refNs, emaNs;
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
        boolean valid = busy > 0 && busy < 1_000_000_000L; // 1초 넘게 걸린 프레임은 일시정지 등이라 버림
        // 지난 프레임 시간을 그 프레임이 쓴 모드 쪽에 넣음 (카메라가 멈춘 프레임만: 움직이는 프레임은 새 계산 비용이 섞여 따로 판단)
        if (testing && sinceSwitch >= SKIP && valid && !OcclusionCuller.movedThisFrame()) SAMPLES[lastMode ? 1 : 0].add(busy);
        boolean mode;
        if (!testing) {
            if (nextTest == 0) nextTest = now + FIRST_NS;
            if (valid && refNs > 0) {
                emaNs += (busy - emaNs) / 32.0;
                // 결정한 뒤 장면이 크게 바뀌어 프레임 시간이 많이 달라졌으면 (최소 간격은 지키고) 일찍 다시 시험
                if ((emaNs > refNs * EARLY_SLOW || emaNs < refNs * EARLY_FAST) && now - decidedAt >= HOLD_MIN_NS) nextTest = Math.min(nextTest, now);
            }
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
                if (++window >= WINDOWS || window >= 4 && obvious()) {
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

    /**
     * 카메라가 움직여 가림 계산을 처음부터 다시 해야 할 때, 그 계산(CPU)이 아끼는 시간보다 싼지.
     * 아끼는 시간 = 마지막 시험에서 멈춘 카메라로 잰 (끔 - 켬) 프레임 시간. 계산 시간 = 지금까지 잰 새 계산 한 번의 평균.
     * 빠른 그래픽 카드에서는 계산이 훨씬 비싸서 움직이는 동안 건너뛰고, 느린 그래픽 카드에서는 계속 계산합니다.
     */
    public static boolean fullPassWorthIt(long passNs) {
        if (!IridiumConfig.INSTANCE.terrainOcclusionAuto || decisions == 0 || passNs <= 0) return true;
        return lastOffNs - lastOnNs > passNs * WORTH;
    }

    /** 새 계산 비용보다 아끼는 시간이 이만큼 커야 움직이는 동안에도 계산 */
    private static final double WORTH = 1.1;

    /** 시험 도중: 양쪽 다 충분히 쟀고 차이가 아주 뚜렷하면 남은 칸을 건너뜀 (느린 쪽을 오래 쓰지 않도록) */
    private static boolean obvious() {
        if (SAMPLES[0].size() < 6 || SAMPLES[1].size() < 6) return false;
        long off = median(SAMPLES[0]), on = median(SAMPLES[1]);
        return on > off * EARLY_SLOW || on < off * EARLY_FAST;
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
        boolean clear = on > off * CLEAR_SLOW || on < off * CLEAR_FAST;
        // 결정이 바뀌면 다시 짧게, 차이가 뚜렷하면 가장 길게, 같은 결정이 이어지면 점점 길게 (시험하는 동안의 손해를 줄임)
        if (decisions > 0 && was != useOn) holdNs = HOLD_MIN_NS;
        else if (clear) holdNs = HOLD_MAX_NS;
        else holdNs = decisions > 0 ? Math.min(HOLD_MAX_NS, holdNs * 2) : HOLD_MIN_NS;
        nextTest = now + holdNs;
        decidedAt = now;
        refNs = emaNs = useOn ? on : off;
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
