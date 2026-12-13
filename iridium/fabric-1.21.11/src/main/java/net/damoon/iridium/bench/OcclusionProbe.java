package net.damoon.iridium.bench;

import org.lwjgl.opengl.GL33C;

/**
 * 벤치마크 진단용: 한 프레임 동안 지형 그리기 범위마다 GL 가림 질의(ANY_SAMPLES_PASSED)를 붙여,
 * 그렸지만 화면에 한 점도 남지 않은(다른 지형에 완전히 가려진) 사각형이 얼마나 되는지 셉니다.
 * 가림 컬링을 더 하면 얼마나 줄일 수 있는지 가늠하는 용도. 일반 플레이에서는 쓰지 않음.
 */
public final class OcclusionProbe {
    private OcclusionProbe() {}

    /** 다음 프레임을 잴지 (Bench 가 켬) */
    public static volatile boolean request;
    /** 이번 프레임을 재는 중 */
    public static boolean active;

    private static int[] queries = new int[0];
    private static int[] quads = new int[0];
    private static byte[] layers = new byte[0];
    /** 마지막 결과의 컷아웃(나뭇잎 등) 몫: 사각형 수 / 가려진 사각형 수 */
    public static long lastCutoutQuads, lastCutoutHiddenQuads;
    private static int n;
    private static boolean pending;

    /** 마지막으로 잰 결과: 범위 수 / 가려진 범위 수 / 사각형 수 / 가려진 사각형 수 */
    public static long lastRanges, lastHiddenRanges, lastQuads, lastHiddenQuads;
    public static int results;

    // ---- 파이프라인 통계 (같은 프레임, 지형 그룹별: 0 불투명+컷아웃, 1 반투명+실) ----
    private static final int[] STAT_TARGETS = {0x82F0 /* VERTEX_SHADER_INVOCATIONS */, 0x82F6 /* CLIPPING_INPUT_PRIMITIVES */,
            0x82F4 /* FRAGMENT_SHADER_INVOCATIONS */};
    private static int[][] statQueries;
    private static final boolean[] statUsed = new boolean[2];
    private static boolean statsSupported = true;
    /** 마지막으로 잰 결과 [그룹][정점 셰이더, 삼각형, 픽셀 셰이더] */
    public static final long[][] lastStats = new long[2][3];

    public static void groupStart(int group) {
        if (!active || !statsSupported) return;
        if (statQueries == null) {
            statQueries = new int[2][3];
            for (int[] q : statQueries) GL33C.glGenQueries(q);
        }
        GL33C.glGetError();
        for (int i = 0; i < 3; i++) GL33C.glBeginQuery(STAT_TARGETS[i], statQueries[group][i]);
        if (GL33C.glGetError() != 0) {
            statsSupported = false;
            return;
        }
        statUsed[group] = true;
    }

    public static void groupEnd(int group) {
        if (!active || !statsSupported || !statUsed[group]) return;
        for (int i = 0; i < 3; i++) GL33C.glEndQuery(STAT_TARGETS[i]);
    }

    /** 프레임 시작 (지형 그리기 준비 전, 렌더 스레드) */
    public static void beginFrame() {
        for (int g = 0; g < 2; g++) {
            if (!statUsed[g]) continue;
            statUsed[g] = false;
            long[] v = new long[1];
            for (int i = 0; i < 3; i++) {
                org.lwjgl.opengl.GL33C.glGetQueryObjecti64v(statQueries[g][i], GL33C.GL_QUERY_RESULT, v);
                lastStats[g][i] = v[0];
            }
        }
        if (pending) {
            long hr = 0, q = 0, hq = 0, cq = 0, chq = 0;
            int[] any = new int[1];
            for (int i = 0; i < n; i++) {
                GL33C.glGetQueryObjectiv(queries[i], GL33C.GL_QUERY_RESULT, any);
                q += quads[i];
                if (layers[i] == 1) cq += quads[i];
                if (any[0] == 0) {
                    hr++;
                    hq += quads[i];
                    if (layers[i] == 1) chq += quads[i];
                }
            }
            lastRanges = n;
            lastHiddenRanges = hr;
            lastQuads = q;
            lastHiddenQuads = hq;
            lastCutoutQuads = cq;
            lastCutoutHiddenQuads = chq;
            results++;
            pending = false;
        }
        active = request;
        request = false;
        n = 0;
    }

    /** 범위 하나를 질의로 감싸서 그림 */
    public static void draw(int mode, int count, int indexType, long offset, int baseVertex, int layer) {
        if (n == queries.length) {
            int len = Math.max(256, n * 2);
            int[] q = new int[len];
            System.arraycopy(queries, 0, q, 0, n);
            int[] more = new int[len - n];
            GL33C.glGenQueries(more);
            System.arraycopy(more, 0, q, n, len - n);
            queries = q;
            int[] qq = new int[len];
            System.arraycopy(quads, 0, qq, 0, n);
            quads = qq;
            byte[] ll = new byte[len];
            System.arraycopy(layers, 0, ll, 0, n);
            layers = ll;
        }
        GL33C.glBeginQuery(GL33C.GL_ANY_SAMPLES_PASSED, queries[n]);
        GL33C.glDrawElementsBaseVertex(mode, count, indexType, offset, baseVertex);
        GL33C.glEndQuery(GL33C.GL_ANY_SAMPLES_PASSED);
        quads[n] = count / 6;
        layers[n] = (byte) layer;
        n++;
        pending = true;
    }
}
