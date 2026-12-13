package net.damoon.iridium.terrain;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.Arrays;

/**
 * 가림 컬링: 다른 지형에 완전히 가려진 지형 조각을 그리지 않습니다 (렌더 스레드, 프레임마다).
 *
 * 바닐라와 Sodium 은 "카메라에서 빈 공간으로 이어지는지"(보이는 칸 그래프)와 시야 범위만 보고 조각을 고르므로,
 * 산 뒤나 언덕 너머처럼 공간으로는 이어져 있지만 실제로는 가려진 조각도 모두 그립니다.
 * 그래픽 처리에서는 가려진 삼각형도 보이는 삼각형과 똑같이 정점 계산·삼각형 준비 비용이 들기 때문에,
 * 이런 조각을 빼면 그 비용이 그대로 줄어듭니다.
 *
 * 방법 (작은 소프트웨어 깊이 버퍼):
 *  1. 보이는 조각 목록을 카메라에서 가까운 순서(바닐라 그래프 순서)로 돌면서
 *  2. 조각의 상자(16x16x16)가 지금까지 그린 가리개에 완전히 가려졌는지 검사 → 가려졌으면 건너뜀
 *  3. 안 가려졌으면 그 조각의 꽉 찬 덩어리 상자(OccluderBoxes)를 가리개로 깊이 버퍼에 그림
 *
 * 화면과 어긋나 잘못 숨기는 일이 없도록 모두 보수적으로 계산합니다:
 *  - 가리개는 픽셀을 "완전히" 덮을 때만, 그 픽셀 안에서 가장 먼 깊이로 기록
 *  - 검사하는 상자는 화면 영역을 한 픽셀씩 넓히고, 가장 가까운 꼭짓점 깊이로 비교
 *  - 카메라 바로 앞(가까운 면)을 넘는 가리개는 잘라서 쓰고, 그런 검사 상자는 항상 보임으로 처리
 *  - 실제 화면과 같은 투영 행렬(화면 흔들림 포함)을 씀
 */
public final class OcclusionCuller {
    private OcclusionCuller() {}

    private static final int W = 192;
    private static final float NEAR_W = 0.05f;

    private static int h = 108;
    /** 픽셀마다 가리개의 "가까움" (1/w, 클수록 가까움). 0 = 가리개 없음 */
    private static float[] buf = new float[W * h];
    private static final Matrix4f VP = new Matrix4f();
    private static final Matrix4f PROJ = new Matrix4f(), VIEW = new Matrix4f();
    private static boolean haveMatrices;
    private static boolean active;

    /** 통계: 지난 프레임에 가려서 뺀 조각 수 / 검사한 조각 수 */
    public static int culled, tested, lastCulled, lastTested;

    // 작업용 (렌더 스레드 전용)
    private static final float[] cx = new float[8], cy = new float[8], cw = new float[8];
    private static final float[] px = new float[12], py = new float[12], pz = new float[12], pw = new float[12];
    private static final float[] qx = new float[12], qy = new float[12], qz = new float[12], qw = new float[12];

    /** LevelRenderer.renderLevel 시작에서: 이번 프레임의 실제 투영·시점 행렬 */
    public static void setMatrices(Matrix4fc projection, Matrix4fc modelView) {
        PROJ.set(projection);
        VIEW.set(modelView);
        haveMatrices = true;
    }

    /** 지형 그리기 준비 시작 */
    public static void begin(boolean enabled, int screenW, int screenH) {
        lastCulled = culled;
        lastTested = tested;
        lastCulledGroups = culledGroups;
        culled = tested = culledGroups = 0;
        active = enabled && haveMatrices;
        haveMatrices = false;
        if (!active) return;
        int nh = screenW > 0 ? Math.max(16, Math.min(256, Math.round(W * (float) screenH / screenW))) : 108;
        if (nh != h || buf.length != W * nh) {
            h = nh;
            buf = new float[W * h];
        } else {
            Arrays.fill(buf, 0f);
        }
        PROJ.mul(VIEW, VP);
        SOLID_DONE.clear();
    }

    public static boolean active() {
        return active;
    }

    // ------------------------------------------------------------------ 검사

    /**
     * 카메라 기준 좌표의 상자가 지금까지 그린 가리개에 완전히 가려졌는지.
     * 판단할 수 없으면(카메라 앞면을 넘음 등) false = 보임.
     */
    /** 묶음(조각 안 같은 방향 면들) 단위 검사. 통계만 따로 셈 */
    public static boolean occludedGroup(float x0, float y0, float z0, float x1, float y1, float z1) {
        int t = tested, c = culled;
        boolean r = occluded(x0, y0, z0, x1, y1, z1);
        tested = t;
        culled = c;
        if (r) culledGroups++;
        return r;
    }

    public static int culledGroups, lastCulledGroups;

    /** 벤치마크일 때만: 가림 계산에 쓴 시간 누적 (나노초) */
    private static final boolean TIMING = System.getProperty("iridium.bench") != null;
    public static long timeNs;

    public static boolean occluded(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!active) return false;
        if (!TIMING) return occluded0(x0, y0, z0, x1, y1, z1);
        long t = System.nanoTime();
        boolean r = occluded0(x0, y0, z0, x1, y1, z1);
        timeNs += System.nanoTime() - t;
        return r;
    }

    private static boolean occluded0(float x0, float y0, float z0, float x1, float y1, float z1) {
        tested++;
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        float nearest = 0f;
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? x0 : x1, y = (i & 2) == 0 ? y0 : y1, z = (i & 4) == 0 ? z0 : z1;
            float w = VP.m03() * x + VP.m13() * y + VP.m23() * z + VP.m33();
            if (w <= NEAR_W) return false;
            float iw = 1f / w;
            float sx = (VP.m00() * x + VP.m10() * y + VP.m20() * z + VP.m30()) * iw;
            float sy = (VP.m01() * x + VP.m11() * y + VP.m21() * z + VP.m31()) * iw;
            sx = (sx * 0.5f + 0.5f) * W;
            sy = (sy * 0.5f + 0.5f) * h;
            if (sx < minX) minX = sx;
            if (sx > maxX) maxX = sx;
            if (sy < minY) minY = sy;
            if (sy > maxY) maxY = sy;
            if (iw > nearest) nearest = iw;
        }
        // 화면 밖이면 (시야 계산 차이) 판단하지 않음
        if (maxX < 0 || maxY < 0 || minX > W || minY > h) return false;
        int ax = Math.max(0, (int) Math.floor(minX) - 1), bx = Math.min(W - 1, (int) Math.floor(maxX) + 1);
        int ay = Math.max(0, (int) Math.floor(minY) - 1), by = Math.min(h - 1, (int) Math.floor(maxY) + 1);
        float need = nearest * 1.0005f;
        float[] b = buf;
        for (int y = ay; y <= by; y++) {
            int row = y * W;
            for (int x = ax; x <= bx; x++) {
                if (b[row + x] <= need) return false;
            }
        }
        culled++;
        return true;
    }

    // ------------------------------------------------------------------ 가리개 그리기

    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet SOLID_DONE = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private static final int[][] NEIGHBORS = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * 조각 (sx, sy, sz) 의 아래·옆 이웃 중 통째로 꽉 찬 불투명 블록인 조각을 가리개로 그림.
     * 블록 데이터의 팔레트만 보고 판단 (팔레트에 isSolidRender 가 아닌 상태가 하나라도 있으면 아님 → 보수적).
     * @param x,y,z 이 조각 원점의 카메라 기준 좌표
     */
    public static void drawSolidNeighbors(long sectionNode, float x, float y, float z) {
        if (!active) return;
        net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) return;
        long t = TIMING ? System.nanoTime() : 0;
        int sx = net.minecraft.core.SectionPos.x(sectionNode), sy = net.minecraft.core.SectionPos.y(sectionNode), sz = net.minecraft.core.SectionPos.z(sectionNode);
        for (int[] d : NEIGHBORS) {
            int nx = sx + d[0], ny = sy + d[1], nz = sz + d[2];
            long key = net.minecraft.core.SectionPos.asLong(nx, ny, nz);
            if (!SOLID_DONE.add(key)) continue;
            float bx = x + d[0] * 16, by = y + d[1] * 16, bz = z + d[2] * 16;
            if (!fullySolid(level, nx, ny, nz)) continue;
            drawBox0(bx, by, bz, bx + 16, by + 16, bz + 16);
        }
        if (TIMING) timeNs += System.nanoTime() - t;
    }

    private static boolean fullySolid(net.minecraft.client.multiplayer.ClientLevel level, int sx, int sy, int sz) {
        int idx = level.getSectionIndexFromSectionY(sy);
        if (idx < 0 || idx >= level.getSectionsCount()) return false;
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
        if (chunk == null) return false;
        net.minecraft.world.level.chunk.LevelChunkSection section = chunk.getSection(idx);
        return !section.hasOnlyAir() && !section.maybeHas(state -> !state.isSolidRender());
    }

    /** 카메라 기준 좌표의 꽉 찬 상자를 가리개로 그림 (카메라 쪽을 향한 면만) */
    public static void drawBox(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!active) return;
        if (!TIMING) {
            drawBox0(x0, y0, z0, x1, y1, z1);
            return;
        }
        long t = System.nanoTime();
        drawBox0(x0, y0, z0, x1, y1, z1);
        timeNs += System.nanoTime() - t;
    }

    private static void drawBox0(float x0, float y0, float z0, float x1, float y1, float z1) {
        // 카메라는 원점. 면의 바깥쪽에 카메라가 있을 때만 그 면이 카메라를 향함
        if (x1 < 0) quad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);       // +X 면 (카메라가 x1 보다 큰 쪽)
        else if (x0 > 0) quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);  // -X 면
        if (y1 < 0) quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        else if (y0 > 0) quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        if (z1 < 0) quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        else if (z0 > 0) quad(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
    }

    /** 볼록 사각형 하나 (평면) 를 카메라 앞면으로 자른 뒤 "완전히 덮은 픽셀"에만 가장 먼 깊이로 기록 */
    private static void quad(float ax, float ay, float az, float bx, float by, float bz,
                             float cxx, float cyy, float czz, float dx, float dy, float dz) {
        // 클립 공간으로
        clip(0, ax, ay, az);
        clip(1, bx, by, bz);
        clip(2, cxx, cyy, czz);
        clip(3, dx, dy, dz);
        int n = 4;
        boolean allIn = pw[0] > NEAR_W && pw[1] > NEAR_W && pw[2] > NEAR_W && pw[3] > NEAR_W;
        if (!allIn) {
            // w = NEAR_W 평면으로 자르기 (Sutherland–Hodgman)
            int m = 0;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                boolean inI = pw[i] > NEAR_W, inJ = pw[j] > NEAR_W;
                if (inI) { qx[m] = px[i]; qy[m] = py[i]; qz[m] = pz[i]; qw[m] = pw[i]; m++; }
                if (inI != inJ) {
                    float t = (NEAR_W - pw[i]) / (pw[j] - pw[i]);
                    qx[m] = px[i] + (px[j] - px[i]) * t;
                    qy[m] = py[i] + (py[j] - py[i]) * t;
                    qz[m] = pz[i] + (pz[j] - pz[i]) * t;
                    qw[m] = NEAR_W;
                    m++;
                }
            }
            if (m < 3) return;
            n = m;
            System.arraycopy(qx, 0, px, 0, n);
            System.arraycopy(qy, 0, py, 0, n);
            System.arraycopy(qz, 0, pz, 0, n);
            System.arraycopy(qw, 0, pw, 0, n);
        }
        // 화면 좌표 + 1/w
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            float iw = 1f / pw[i];
            float sx = (px[i] * iw * 0.5f + 0.5f) * W;
            float sy = (py[i] * iw * 0.5f + 0.5f) * h;
            px[i] = sx;
            py[i] = sy;
            pw[i] = iw;
            if (sx < minX) minX = sx;
            if (sx > maxX) maxX = sx;
            if (sy < minY) minY = sy;
            if (sy > maxY) maxY = sy;
        }
        int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(W - 1, (int) Math.ceil(maxX) - 1);
        int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(h - 1, (int) Math.ceil(maxY) - 1);
        if (x0 > x1 || y0 > y1) return;
        // 넓이 부호로 감는 방향 통일 (안쪽이 edge >= 0 이 되게)
        float area = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += px[i] * py[j] - px[j] * py[i];
        }
        if (Math.abs(area) < 1e-6f) return;
        float sgn = area > 0 ? 1f : -1f;
        // 1/w 의 화면 평면: iw = A*x + B*y + C (평면 다각형이므로 정확함) — 가장 큰 삼각형으로 구함
        int i0 = 0, i1 = 1, i2 = 2;
        float best = 0;
        for (int k = 1; k + 1 < n; k++) {
            float a2 = Math.abs((px[k] - px[0]) * (py[k + 1] - py[0]) - (px[k + 1] - px[0]) * (py[k] - py[0]));
            if (a2 > best) { best = a2; i1 = k; i2 = k + 1; }
        }
        float ux = px[i1] - px[i0], uy = py[i1] - py[i0], uw = pw[i1] - pw[i0];
        float vx = px[i2] - px[i0], vy = py[i2] - py[i0], vw = pw[i2] - pw[i0];
        float det = ux * vy - uy * vx;
        if (Math.abs(det) < 1e-6f) return;
        float A = (uw * vy - vw * uy) / det;
        float B = (vw * ux - uw * vx) / det;
        float C = pw[i0] - A * px[i0] - B * py[i0];
        // 픽셀 [x, x+1] x [y, y+1] 에서 가장 먼(작은) 1/w: 모서리 중 A*x+B*y 가 가장 작은 곳
        float offW = Math.min(A, 0f) + Math.min(B, 0f);
        // 변마다 edge(x, y) = ea*x + eb*y + ec (안쪽 >= 0). 픽셀 전체가 안쪽인지 = 가장 불리한 모서리에서 >= 0
        float[] ea = EA, eb = EB, ec = EC;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float a = -(py[j] - py[i]) * sgn, bb = (px[j] - px[i]) * sgn;
            float c = -(a * px[i] + bb * py[i]);
            ea[i] = a;
            eb[i] = bb;
            ec[i] = c + Math.min(a, 0f) + Math.min(bb, 0f); // 가장 불리한 모서리로 미리 옮겨 둠
        }
        // 줄마다 "픽셀 전체가 모든 변의 안쪽"인 x 범위를 구해 그 구간만 채움 (픽셀마다 변을 검사하지 않음)
        float[] b = buf;
        for (int y = y0; y <= y1; y++) {
            float lo = x0, hi = x1;
            for (int i = 0; i < n && lo <= hi; i++) {
                float a = ea[i], r = eb[i] * y + ec[i]; // a*x + r >= 0
                // 나눗셈 반올림으로 경계 픽셀을 잘못 넣지 않도록 1/1000 픽셀 더 안쪽으로
                if (a > 1e-12f) lo = Math.max(lo, -r / a + 1e-3f);
                else if (a < -1e-12f) hi = Math.min(hi, -r / a - 1e-3f);
                else if (r < 0) hi = -1;
            }
            int xs = (int) Math.ceil(lo), xe = (int) Math.floor(hi);
            if (xs < x0) xs = x0;
            if (xe > x1) xe = x1;
            if (xs > xe) continue;
            int row = y * W;
            float iw = (A * xs + B * y + C + offW) * 0.9995f, step = A * 0.9995f;
            for (int x = xs; x <= xe; x++, iw += step) {
                if (iw > b[row + x]) b[row + x] = iw;
            }
        }
    }

    private static final float[] EA = new float[12], EB = new float[12], EC = new float[12];

    private static void clip(int i, float x, float y, float z) {
        Matrix4f m = VP;
        px[i] = m.m00() * x + m.m10() * y + m.m20() * z + m.m30();
        py[i] = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
        pz[i] = m.m02() * x + m.m12() * y + m.m22() * z + m.m32();
        pw[i] = m.m03() * x + m.m13() * y + m.m23() * z + m.m33();
    }
}
