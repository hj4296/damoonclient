package net.damoon.iridium.terrain;

/**
 * 지형 조각(16x16x16) 안에서 "빛이 하나도 통과하지 못하는 꽉 찬 덩어리"를 상자 몇 개로 정리합니다 (청크 빌드 스레드).
 * 가림 컬링(OcclusionCuller)이 이 상자들을 가리개로 써서, 그 뒤에 완전히 숨은 조각을 그리지 않게 합니다.
 *
 * 만드는 법: 조각을 가로세로 2x2 블록 기둥 64개로 나누고, 기둥마다 위에서부터 "4칸이 모두 불투명한 층"이
 * 처음 나오는 곳부터 아래로 계속 불투명한 층까지를 상자 하나로 잡습니다 (지형 표면 바로 아래 꽉 찬 부분).
 * 이웃 기둥과 높이가 같으면 직사각형으로 합쳐서 상자 수를 줄입니다.
 *
 * 불투명 판정은 바닐라의 보이는 칸 계산(VisGraph)과 같은 기준(isSolidRender: 꽉 찬 불투명 블록)을 씁니다.
 * 바닐라도 이런 블록과 맞닿은 면은 아예 그리지 않으므로, 상자 바깥에서 보면 항상 실제로 그려진 불투명 면이
 * 상자와 같거나 더 가까운 곳에 있습니다. 그래서 상자 뒤에 숨은 것은 실제 화면에서도 반드시 가려집니다.
 *
 * 상자 하나 = int 하나: x0,x1,z0,z1 (2블록 단위 0~8, 4비트씩) | y0,y1 (블록 단위 0~16, 5비트씩)
 */
public final class OccluderBoxes {
    private OccluderBoxes() {}

    public static final int[] NONE = new int[0];
    /** 조각 전체가 꽉 찬 상자 */
    public static final int FULL = pack(0, 8, 0, 8, 0, 16);

    private static final int G = 8;

    public static int x0(int b) { return (b & 15) << 1; }
    public static int x1(int b) { return ((b >>> 4) & 15) << 1; }
    public static int z0(int b) { return ((b >>> 8) & 15) << 1; }
    public static int z1(int b) { return ((b >>> 12) & 15) << 1; }
    public static int y0(int b) { return (b >>> 16) & 31; }
    public static int y1(int b) { return (b >>> 21) & 31; }

    private static int pack(int gx0, int gx1, int gz0, int gz1, int y0, int y1) {
        return gx0 | gx1 << 4 | gz0 << 8 | gz1 << 12 | y0 << 16 | y1 << 21;
    }

    /**
     * @param opaque 4096칸 불투명 여부 (VisGraph 와 같은 순서: x + z*16 + y*256), long 64개
     */
    public static int[] compute(long[] opaque) {
        if (opaque == null || opaque.length == 0) return NONE;
        int[] runLo = new int[G * G], runHi = new int[G * G];
        int found = 0;
        for (int gz = 0; gz < G; gz++) {
            for (int gx = 0; gx < G; gx++) {
                int top = -1;
                for (int y = 15; y >= 0; y--) if (layerFull(opaque, gx, gz, y)) { top = y; break; }
                int g = gz * G + gx;
                if (top < 0) continue;
                int bottom = top;
                while (bottom > 0 && layerFull(opaque, gx, gz, bottom - 1)) bottom--;
                runLo[g] = bottom;
                runHi[g] = top + 1;
                found++;
            }
        }
        if (found == 0) return NONE;
        // 같은 높이의 이웃 기둥끼리 직사각형으로 합침 (x 방향으로 늘리고, 그다음 z 방향으로)
        boolean[] used = new boolean[G * G];
        int[] out = new int[G * G];
        int n = 0;
        for (int gz = 0; gz < G; gz++) {
            for (int gx = 0; gx < G; gx++) {
                int g = gz * G + gx;
                if (used[g] || runHi[g] == 0) continue;
                int lo = runLo[g], hi = runHi[g];
                int ex = gx + 1;
                while (ex < G && !used[gz * G + ex] && runLo[gz * G + ex] == lo && runHi[gz * G + ex] == hi) ex++;
                int ez = gz + 1;
                outer:
                while (ez < G) {
                    for (int x = gx; x < ex; x++) {
                        int h = ez * G + x;
                        if (used[h] || runLo[h] != lo || runHi[h] != hi) break outer;
                    }
                    ez++;
                }
                for (int z = gz; z < ez; z++) for (int x = gx; x < ex; x++) used[z * G + x] = true;
                out[n++] = pack(gx, ex, gz, ez, lo, hi);
            }
        }
        int[] r = new int[n];
        System.arraycopy(out, 0, r, 0, n);
        return r;
    }

    /** 기둥 (gx, gz) 의 층 y 에서 2x2 = 4칸이 모두 불투명한지 */
    private static boolean layerFull(long[] opaque, int gx, int gz, int y) {
        // 칸 번호 = x + z*16 + y*256. 한 long = 64칸 = z 4줄. 층 y 의 z줄 z 는 long (y*4 + z/4) 의 (z%4)*16 비트부터
        int z = gz * 2;
        int word = y * 4 + (z >> 2);
        if (word >= opaque.length) return false;
        long w = opaque[word];
        long rowMask = 0x3L << (gx * 2);
        int i = z & 3;
        long mask = rowMask << (i * 16) | rowMask << ((i + 1) * 16);
        return (w & mask) == mask;
    }
}
