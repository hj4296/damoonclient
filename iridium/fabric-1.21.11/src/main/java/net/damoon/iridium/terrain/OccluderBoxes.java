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
     * 결과 배열: [촘촘한 상자 수 n, 촘촘한 상자 n개(2x2 기둥), 굵은 상자들(4x4 기둥)]. 상자가 없으면 NONE.
     * 가까운 조각은 촘촘한 상자를, 먼 조각(화면에서 작음)은 굵은 상자를 써서 계산을 줄임.
     * @param opaque 4096칸 불투명 여부 (VisGraph 와 같은 순서: x + z*16 + y*256), long 64개
     */
    public static int[] compute(long[] opaque) {
        if (opaque == null || opaque.length == 0) return NONE;
        int[] fine = compute(opaque, 2);
        if (fine.length == 0) return NONE;
        int[] coarse = compute(opaque, 4);
        int[] r = new int[1 + fine.length + coarse.length];
        r[0] = fine.length;
        System.arraycopy(fine, 0, r, 1, fine.length);
        System.arraycopy(coarse, 0, r, 1 + fine.length, coarse.length);
        return r;
    }

    /** 통째로 꽉 찬 조각인지 */
    public static boolean isFull(int[] boxes) {
        return boxes.length >= 2 && boxes[0] == 1 && boxes[1] == FULL;
    }

    /** @param gs 기둥 한 변의 블록 수 (2 또는 4) */
    private static int[] compute(long[] opaque, int gs) {
        int g = 16 / gs;
        int[] runLo = new int[g * g], runHi = new int[g * g];
        int found = 0;
        for (int gz = 0; gz < g; gz++) {
            for (int gx = 0; gx < g; gx++) {
                int top = -1;
                for (int y = 15; y >= 0; y--) if (layerFull(opaque, gx, gz, y, gs)) { top = y; break; }
                if (top < 0) continue;
                int bottom = top;
                while (bottom > 0 && layerFull(opaque, gx, gz, bottom - 1, gs)) bottom--;
                runLo[gz * g + gx] = bottom;
                runHi[gz * g + gx] = top + 1;
                found++;
            }
        }
        if (found == 0) return NONE;
        // 같은 높이의 이웃 기둥끼리 직사각형으로 합침 (x 방향으로 늘리고, 그다음 z 방향으로)
        boolean[] used = new boolean[g * g];
        int[] out = new int[g * g];
        int n = 0;
        int u = gs / 2; // 2블록 단위로 바꿈
        for (int gz = 0; gz < g; gz++) {
            for (int gx = 0; gx < g; gx++) {
                int i = gz * g + gx;
                if (used[i] || runHi[i] == 0) continue;
                int lo = runLo[i], hi = runHi[i];
                int ex = gx + 1;
                while (ex < g && !used[gz * g + ex] && runLo[gz * g + ex] == lo && runHi[gz * g + ex] == hi) ex++;
                int ez = gz + 1;
                outer:
                while (ez < g) {
                    for (int x = gx; x < ex; x++) {
                        int h = ez * g + x;
                        if (used[h] || runLo[h] != lo || runHi[h] != hi) break outer;
                    }
                    ez++;
                }
                for (int z = gz; z < ez; z++) for (int x = gx; x < ex; x++) used[z * g + x] = true;
                out[n++] = pack(gx * u, ex * u, gz * u, ez * u, lo, hi);
            }
        }
        int[] r = new int[n];
        System.arraycopy(out, 0, r, 0, n);
        return r;
    }

    /** 기둥 (gx, gz) 의 층 y 에서 gs x gs 칸이 모두 불투명한지 */
    private static boolean layerFull(long[] opaque, int gx, int gz, int y, int gs) {
        // 칸 번호 = x + z*16 + y*256. 한 long = 64칸 = z 4줄. 층 y 의 z줄 z 는 long (y*4 + z/4) 의 (z%4)*16 비트부터
        long rowMask = ((1L << gs) - 1) << (gx * gs);
        for (int z = gz * gs; z < gz * gs + gs; z++) {
            int word = y * 4 + (z >> 2);
            if (word >= opaque.length) return false;
            long mask = rowMask << ((z & 3) * 16);
            if ((opaque[word] & mask) != mask) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 반투명·실 층 상자

    /**
     * 반투명(물·얼음·유리)과 실 층 정점이 들어 있는 상자 (조각 원점 기준).
     * [0..5] = 반투명 minX, minY, minZ, maxX, maxY, maxZ, [6..11] = 실. 그 층이 없으면 min > max.
     * 두 층 모두 없으면 null. 정렬(시점에 따라 순서 바꾸기)은 순서만 바꾸므로 상자는 그대로 맞음.
     */
    public static float[] layerBounds(com.mojang.blaze3d.vertex.MeshData translucent, com.mojang.blaze3d.vertex.MeshData tripwire) {
        if (translucent == null && tripwire == null) return null;
        float[] out = new float[12];
        bounds(translucent, out, 0);
        bounds(tripwire, out, 6);
        return out;
    }

    private static void bounds(com.mojang.blaze3d.vertex.MeshData mesh, float[] out, int o) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        if (mesh != null) {
            com.mojang.blaze3d.vertex.MeshData.DrawState st = mesh.drawState();
            com.mojang.blaze3d.vertex.VertexFormat fmt = st.format();
            if (fmt.contains(com.mojang.blaze3d.vertex.VertexFormatElement.POSITION)) {
                int stride = fmt.getVertexSize();
                long base = org.lwjgl.system.MemoryUtil.memAddress(mesh.vertexBuffer()) + fmt.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.POSITION);
                int n = st.vertexCount();
                for (int i = 0; i < n; i++) {
                    long p = base + (long) i * stride;
                    float x = org.lwjgl.system.MemoryUtil.memGetFloat(p), y = org.lwjgl.system.MemoryUtil.memGetFloat(p + 4), z = org.lwjgl.system.MemoryUtil.memGetFloat(p + 8);
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                    if (z < minZ) minZ = z;
                    if (z > maxZ) maxZ = z;
                }
            } else {
                // 위치를 알 수 없으면 조각 전체 + 여유 (항상 그리는 쪽으로)
                minX = minY = minZ = -1e6f;
                maxX = maxY = maxZ = 1e6f;
            }
        }
        out[o] = minX; out[o + 1] = minY; out[o + 2] = minZ;
        out[o + 3] = maxX; out[o + 4] = maxY; out[o + 5] = maxZ;
    }

    /** 진단(벤치마크): 한 프레임 동안 반투명 층 정보를 모음 */
    public static java.util.List<String> DEBUG;
    public static int DEBUG_QUADS;

    /** 이 층(반투명·실)의 정점 상자가 가림 버퍼에 완전히 가려졌는지 (렌더 스레드, 가림 계산 뒤) */
    public static boolean layerHidden(float[] lb, net.minecraft.client.renderer.chunk.ChunkSectionLayer layer, net.minecraft.core.BlockPos origin,
                                      double camX, double camY, double camZ) {
        if (lb == null) return false;
        int o;
        if (layer == net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRANSLUCENT) o = 0;
        else if (layer == net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRIPWIRE) o = 6;
        else return false;
        if (lb[o] > lb[o + 3]) return false;
        float x = (float) (origin.getX() - camX), y = (float) (origin.getY() - camY), z = (float) (origin.getZ() - camZ);
        if (DEBUG != null && o == 0) {
            OcclusionCuller.debugMark(x + lb[o] - 0.05f, y + lb[o + 1] - 0.05f, z + lb[o + 2] - 0.05f, x + lb[o + 3] + 0.05f, y + lb[o + 4] + 0.05f, z + lb[o + 5] + 0.05f);
            DEBUG.add(String.format(java.util.Locale.ROOT, "%5d (%4.0f %4.0f %4.0f) 상자 %.0f..%.0f %.0f..%.0f %.0f..%.0f : %s", DEBUG_QUADS,
                    x, y, z, lb[0], lb[3], lb[1], lb[4], lb[2], lb[5],
                    OcclusionCuller.debugCoverage(x + lb[o] - 0.05f, y + lb[o + 1] - 0.05f, z + lb[o + 2] - 0.05f, x + lb[o + 3] + 0.05f, y + lb[o + 4] + 0.05f, z + lb[o + 5] + 0.05f)));
        }
        // 부동소수 오차 여유
        return OcclusionCuller.occludedObject(x + lb[o] - 0.05f, y + lb[o + 1] - 0.05f, z + lb[o + 2] - 0.05f,
                x + lb[o + 3] + 0.05f, y + lb[o + 4] + 0.05f, z + lb[o + 5] + 0.05f);
    }
}
