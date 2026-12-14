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
    /** 이 거리(블록) 안의 조각만 촘촘한 가리개 상자를 씀 */
    private static final float FINE_DIST2 = 64f * 64f;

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
        // 이번 프레임 가림 계산(pass)이 돌기 전까지는 꺼 둠 (지난 프레임 버퍼를 쓰지 않도록)
        active = false;
    }

    /** 이번 프레임에 가려서 뺀 조각 (SectionPos long) */
    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet CULLED = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    public static boolean isCulledSection(long sectionNode) {
        return active && CULLED.contains(sectionNode);
    }

    /**
     * 프레임마다 한 번, 엔티티 고르기 전에: 보이는 조각 목록을 카메라에서 가까운 순서(바닐라 그래프 순서)로 돌며
     * 가려진 조각을 표시하고, 안 가려진 조각의 가리개를 그림. 이 버퍼를 지형·엔티티·블록 엔티티가 함께 씀.
     */
    public static void runPass(Iterable<net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection> sections,
                               boolean enabled, int screenW, int screenH, double camX, double camY, double camZ) {
        // 카메라가 지난 프레임에서 움직였는지 (자동 판단이 멈춘 카메라 프레임만 비교에 쓰고, 움직일 때 새 계산을 할지 고름)
        if (haveMatrices) {
            PROJ.mul(VIEW, TMP);
            movedThisFrame = camX != prevX || camY != prevY || camZ != prevZ || !TMP.equals(PREV_VP);
            PREV_VP.set(TMP);
            prevX = camX;
            prevY = camY;
            prevZ = camZ;
        }
        // 카메라·화면 행렬·보이는 조각·블록이 지난 계산과 모두 같으면 버퍼와 결과를 그대로 다시 씀 (가만히 서 있을 때)
        if (enabled && haveMatrices && canReuse(sections, screenW, screenH, camX, camY, camZ)) {
            reuseFrame();
            return;
        }
        reuseValid = false;
        // 새로 계산해야 하는데 그 비용(CPU)이 아끼는 시간보다 크면 이번 프레임은 가림 컬링 없이 그림 (화면은 같음).
        // 카메라가 멈추면 (너무 잦지 않게) 다시 계산해서 그 뒤 프레임들이 다시 씀
        long now = System.nanoTime();
        if (enabled && haveMatrices && !OcclusionGovernor.fullPassWorthIt(fullPassNs)
                && (movedThisFrame || now - lastFullAt < STILL_GAP_NS)) {
            begin(false, screenW, screenH);
            CULLED.clear();
            skippedPasses++;
            return;
        }
        int epoch = EPOCH.get();
        begin(enabled, screenW, screenH);
        CULLED.clear();
        if (!active) return;
        lastFullAt = now;
        int n = 0;
        for (net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection section : sections) {
            net.minecraft.client.renderer.chunk.SectionMesh mesh = section.getSectionMesh();
            n++;
            if (mesh == net.minecraft.client.renderer.chunk.CompiledSectionMesh.UNCOMPILED || mesh == net.minecraft.client.renderer.chunk.CompiledSectionMesh.EMPTY) continue;
            net.minecraft.core.BlockPos o = section.getRenderOrigin();
            float x = (float) (o.getX() - camX), y = (float) (o.getY() - camY), z = (float) (o.getZ() - camZ);
            // 블록 모델이 칸 밖으로 조금 튀어나올 수 있어 반 블록 넓혀서 검사
            if (occluded(x - 0.5f, y - 0.5f, z - 0.5f, x + 16.5f, y + 16.5f, z + 16.5f)) {
                CULLED.add(section.getSectionNode());
                continue;
            }
            int[] boxes = mesh instanceof OccluderHolder holder ? holder.iridium$occluders() : OccluderBoxes.NONE;
            if (boxes.length > 0) {
                // 가까운 조각(가운데까지 64블록 안)은 촘촘한 상자, 먼 조각은 굵은 상자
                float mx = x + 8, my = y + 8, mz = z + 8;
                int nf = boxes[0];
                int from, to;
                if (mx * mx + my * my + mz * mz < FINE_DIST2) { from = 1; to = 1 + nf; } else { from = 1 + nf; to = boxes.length; }
                for (int i = from; i < to; i++) {
                    int b = boxes[i];
                    drawBox(x + OccluderBoxes.x0(b), y + OccluderBoxes.y0(b), z + OccluderBoxes.z0(b),
                            x + OccluderBoxes.x1(b), y + OccluderBoxes.y1(b), z + OccluderBoxes.z1(b));
                }
            }
            // 옆·아래 조각이 통째로 꽉 찬 불투명 블록이면(산 속·땅속) 그 조각도 가리개로 (보이는 조각 목록에 없을 때가 많음)
            if (!OccluderBoxes.isFull(boxes)) drawSolidNeighbors(section.getSectionNode(), x, y, z);
        }
        // 다음 프레임에 다시 쓸 수 있게 이번 계산의 입력을 기억
        keyCount = n;
        keyVisGen = ChunkListBuilder.visGen;
        keyEpoch = epoch;
        keyW = screenW;
        keyH = screenH;
        keyX = camX;
        keyY = camY;
        keyZ = camZ;
        passCulled = culled;
        passTested = tested;
        passOffscreen = offscreen;
        reuseValid = !NO_REUSE;
        fullPasses++;
        long took = System.nanoTime() - now;
        fullPassNs = fullPassNs == 0 ? took : fullPassNs + (took - fullPassNs) / 8;
    }

    /** 카메라가 지난 프레임에서 움직였는지 */
    private static boolean movedThisFrame;
    private static final Matrix4f PREV_VP = new Matrix4f();
    private static double prevX = Double.NaN, prevY, prevZ;
    /** 새 계산 한 번의 시간 (이동 평균, 나노초) */
    public static long fullPassNs;
    /** 마지막 새 계산 시각, 이득이 없을 때 카메라가 멈춘 상태에서 새 계산 사이 최소 간격 */
    private static long lastFullAt;
    private static final long STILL_GAP_NS = 100_000_000L;
    /** 통계: 비용이 더 커서 새 계산을 건너뛴 프레임 */
    public static long skippedPasses;

    public static boolean movedThisFrame() {
        return movedThisFrame;
    }

    // ------------------------------------------------------------------ 지난 계산 다시 쓰기

    /** 조각 위치·블록·메시가 바뀔 때마다 올라가는 세대 번호 (RenderSectionEpochMixin, ClientChunkEpochMixin) */
    private static final java.util.concurrent.atomic.AtomicInteger EPOCH = new java.util.concurrent.atomic.AtomicInteger();
    /** 벤치마크 비교용: -Diridium.bench.noreuse=true 면 매 프레임 다시 계산 (움직이는 카메라와 같은 비용) */
    private static final boolean NO_REUSE = System.getProperty("iridium.bench") != null && Boolean.getBoolean("iridium.bench.noreuse");
    private static boolean reuseValid;
    private static int keyCount, keyVisGen, keyEpoch, keyW, keyH, passCulled, passTested, passOffscreen;
    private static double keyX, keyY, keyZ;
    private static final Matrix4f TMP = new Matrix4f();
    /** 통계 (누적): 가림 계산을 새로 한 프레임 / 지난 계산을 다시 쓴 프레임 */
    public static long fullPasses, reusedFrames;

    /** 지형 조각·메시·구역 버퍼가 바뀔 때마다 오르는 번호 (지난 계산을 다시 써도 되는지 판단) */
    public static int epoch() {
        return EPOCH.get();
    }

    public static void bumpEpoch() {
        EPOCH.incrementAndGet();
    }

    private static boolean canReuse(Iterable<net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection> sections,
                                    int screenW, int screenH, double camX, double camY, double camZ) {
        if (!reuseValid || EPOCH.get() != keyEpoch || screenW != keyW || screenH != keyH || camX != keyX || camY != keyY || camZ != keyZ) return false;
        PROJ.mul(VIEW, TMP);
        if (!TMP.equals(VP)) return false;
        // 보이는 조각 목록은 바닐라가 비우고 다시 채울 때만 바뀜(visGen), 조각의 위치·메시가 바뀌면 세대 번호가 오름 → 조각을 하나씩 비교하지 않아도 됨
        if (ChunkListBuilder.visGen != keyVisGen) return false;
        if (sections instanceof java.util.Collection<?> c) return c.size() == keyCount;
        int i = 0;
        for (net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection ignored : sections) i++;
        return i == keyCount;
    }

    private static void reuseFrame() {
        lastCulled = culled;
        lastTested = tested;
        lastCulledGroups = culledGroups;
        lastOffscreen = offscreen;
        culled = passCulled;
        tested = passTested;
        offscreen = passOffscreen;
        culledGroups = 0;
        active = true;
        haveMatrices = false;
        reusedFrames++;
    }

    /** 엔티티 등 지형 밖 물체 검사 (조각 통계에 넣지 않음) */
    public static boolean occludedObject(float x0, float y0, float z0, float x1, float y1, float z1) {
        int t = tested, c = culled;
        boolean r = occluded(x0, y0, z0, x1, y1, z1);
        tested = t;
        culled = c;
        return r;
    }

    private static void begin(boolean enabled, int screenW, int screenH) {
        lastCulled = culled;
        lastTested = tested;
        lastCulledGroups = culledGroups;
        lastOffscreen = offscreen;
        culled = tested = culledGroups = offscreen = 0;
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
    /** 통계: 화면 밖이라 뺀 수 (조각·묶음·물체 모두) */
    public static int offscreen, lastOffscreen;

    /** 진단(벤치마크): 상자를 검사해서 "보인다"고 판단한 픽셀(가리개가 뒤에 있는 픽셀)을 표시 */
    public static boolean[] DEBUG_FAIL;

    public static void debugMark(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!active) return;
        if (DEBUG_FAIL == null || DEBUG_FAIL.length != W * h) DEBUG_FAIL = new boolean[W * h];
        debugMarking = true;
        try {
            occluded0(x0, y0, z0, x1, y1, z1);
        } finally {
            debugMarking = false;
        }
    }

    private static boolean debugMarking;

    public static void debugDumpFail(java.nio.file.Path file) {
        if (DEBUG_FAIL == null) return;
        try {
            StringBuilder sb = new StringBuilder();
            byte[] head = ("P6\n" + W + " " + h + "\n255\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            byte[] px = new byte[W * h * 3];
            for (int y = 0; y < h; y++) for (int x = 0; x < W; x++) {
                float v = buf[y * W + x];
                int g = v <= 0 ? 0 : Math.max(1, 255 - (int) Math.min(254f, (1f / v)));
                int o = ((h - 1 - y) * W + x) * 3;
                if (DEBUG_FAIL[y * W + x]) { px[o] = (byte) 255; px[o + 1] = 0; px[o + 2] = 0; }
                else { px[o] = (byte) g; px[o + 1] = (byte) g; px[o + 2] = (byte) g; }
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            out.write(head);
            out.write(px);
            java.nio.file.Files.write(file, out.toByteArray());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        DEBUG_FAIL = null;
    }

    /** 벤치마크일 때만: 가림 계산에 쓴 시간 누적 (나노초) */
    private static final boolean TIMING = System.getProperty("iridium.bench") != null;
    public static long timeNs, testNs, drawNs, neighborNs;

    public static boolean occluded(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!active) return false;
        if (!TIMING) return occluded0(x0, y0, z0, x1, y1, z1);
        long t = System.nanoTime();
        boolean r = occluded0(x0, y0, z0, x1, y1, z1);
        { long d = System.nanoTime() - t; timeNs += d; testNs += d; }
        return r;
    }

    /** 검사 상자의 테두리 여유 (가림 버퍼 픽셀 단위) */
    private static final float TEST_MARGIN = 0.5f;
    // 검사용 작업 배열: 꼭짓점 8개의 화면 좌표와 1/w
    private static final float[] tx = new float[8], ty = new float[8], tw = new float[8];
    private static final float[] fx = new float[4], fy = new float[4], fw = new float[4];

    /**
     * 상자가 가려졌는지: 카메라를 향한 면(최대 3개)을 픽셀마다 그 면의 실제 깊이로 비교.
     * 볼록한 상자는 앞면들이 화면에 비친 모양 전체를 덮고, 어떤 시선에서도 상자에서 가장 가까운 점은 앞면 위에 있으므로,
     * 앞면이 닿는 모든 픽셀에서 가리개가 그 면보다 앞에 있으면 상자 전체가 가려진 것.
     * 픽셀은 TEST_MARGIN 만큼 넓혀서 "조금이라도 닿으면" 검사하고, 깊이는 넓힌 픽셀 안에서 가장 가까운 값으로 비교 (보수적).
     */
    private static boolean occluded0(float x0, float y0, float z0, float x1, float y1, float z1) {
        tested++;
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        int near = 0;
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? x0 : x1, y = (i & 2) == 0 ? y0 : y1, z = (i & 4) == 0 ? z0 : z1;
            float w = VP.m03() * x + VP.m13() * y + VP.m23() * z + VP.m33();
            if (w <= NEAR_W) return false;
            float iw = 1f / w;
            float sx = ((VP.m00() * x + VP.m10() * y + VP.m20() * z + VP.m30()) * iw * 0.5f + 0.5f) * W;
            float sy = ((VP.m01() * x + VP.m11() * y + VP.m21() * z + VP.m31()) * iw * 0.5f + 0.5f) * h;
            tx[i] = sx;
            ty[i] = sy;
            tw[i] = iw;
            if (iw > tw[near]) near = i;
            if (sx < minX) minX = sx;
            if (sx > maxX) maxX = sx;
            if (sy < minY) minY = sy;
            if (sy > maxY) maxY = sy;
        }
        // 화면 밖(시야 범위 밖)이면 그릴 픽셀이 없음 → 뺌. 경계에 걸치면 아래에서 화면 안 부분만 검사
        if (maxX < -0.01f || maxY < -0.01f || minX > W + 0.01f || minY > h + 0.01f) {
            culled++;
            offscreen++;
            return true;
        }
        // 빠른 확인: 가장 가까운 꼭짓점이 있는 픽셀에서 가리개가 그 꼭짓점보다 뒤면 바로 "보임"
        // (그 픽셀에서 상자의 가장 가까운 깊이는 이 꼭짓점 깊이 이상이므로, 아래 정밀 검사도 반드시 "보임"으로 끝남)
        if (!debugMarking) {
            int px0 = (int) Math.floor(tx[near]), py0 = (int) Math.floor(ty[near]);
            if (px0 >= 0 && px0 < W && py0 >= 0 && py0 < h && buf[py0 * W + px0] <= tw[near] * 1.0005f) return false;
        }
        // 꼭짓점 번호: bit0 = x1, bit1 = y1, bit2 = z1. 카메라(원점)가 면 바깥쪽에 있을 때만 그 면이 카메라를 향함
        int faces = 0;
        if (x1 < 0) { if (!faceHidden(1, 3, 7, 5) && !debugMarking) return false; faces++; }
        else if (x0 > 0) { if (!faceHidden(0, 2, 6, 4) && !debugMarking) return false; faces++; }
        if (y1 < 0) { if (!faceHidden(2, 3, 7, 6) && !debugMarking) return false; faces++; }
        else if (y0 > 0) { if (!faceHidden(0, 1, 5, 4) && !debugMarking) return false; faces++; }
        if (z1 < 0) { if (!faceHidden(4, 5, 7, 6) && !debugMarking) return false; faces++; }
        else if (z0 > 0) { if (!faceHidden(0, 1, 3, 2) && !debugMarking) return false; faces++; }
        if (faces == 0) return false; // 카메라가 상자 안
        culled++;
        return true;
    }

    /** 면 하나(꼭짓점 4개 번호)가 닿는 모든 픽셀에서 가려졌으면 true (= 이 면은 안 보임) */
    private static boolean faceHidden(int a, int b, int c, int d) {
        fx[0] = tx[a]; fy[0] = ty[a]; fw[0] = tw[a];
        fx[1] = tx[b]; fy[1] = ty[b]; fw[1] = tw[b];
        fx[2] = tx[c]; fy[2] = ty[c]; fw[2] = tw[c];
        fx[3] = tx[d]; fy[3] = ty[d]; fw[3] = tw[d];
        float minX = Math.min(Math.min(fx[0], fx[1]), Math.min(fx[2], fx[3])), maxX = Math.max(Math.max(fx[0], fx[1]), Math.max(fx[2], fx[3]));
        float minY = Math.min(Math.min(fy[0], fy[1]), Math.min(fy[2], fy[3])), maxY = Math.max(Math.max(fy[0], fy[1]), Math.max(fy[2], fy[3]));
        int ax = Math.max(0, (int) Math.floor(minX - TEST_MARGIN)), bx = Math.min(W - 1, (int) Math.floor(maxX + TEST_MARGIN));
        int ay = Math.max(0, (int) Math.floor(minY - TEST_MARGIN)), by = Math.min(h - 1, (int) Math.floor(maxY + TEST_MARGIN));
        if (ax > bx || ay > by) return true; // 이 면은 화면 밖
        float[] b0 = buf;
        float area = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            area += fx[i] * fy[j] - fx[j] * fy[i];
        }
        float nearest = Math.max(Math.max(fw[0], fw[1]), Math.max(fw[2], fw[3]));
        if (Math.abs(area) < 0.01f) {
            // 거의 옆에서 본 면: 사각형 범위 전체를 가장 가까운 깊이로 검사 (단순하고 보수적)
            float need = nearest * 1.0005f;
            for (int y = ay; y <= by; y++) {
                int row = y * W;
                for (int x = ax; x <= bx; x++) if (b0[row + x] <= need) return false;
            }
            return true;
        }
        float sgn = area > 0 ? 1f : -1f;
        // 1/w 평면 (평면 사각형이라 화면에서 선형): 가장 큰 삼각형으로
        int i1 = 1, i2 = 2;
        float best = 0;
        for (int k = 1; k < 3; k++) {
            float a2 = Math.abs((fx[k] - fx[0]) * (fy[k + 1] - fy[0]) - (fx[k + 1] - fx[0]) * (fy[k] - fy[0]));
            if (a2 > best) { best = a2; i1 = k; i2 = k + 1; }
        }
        float ux = fx[i1] - fx[0], uy = fy[i1] - fy[0], uw = fw[i1] - fw[0];
        float vx = fx[i2] - fx[0], vy = fy[i2] - fy[0], vw = fw[i2] - fw[0];
        float det = ux * vy - uy * vx;
        float A = (uw * vy - vw * uy) / det;
        float B = (vw * ux - uw * vx) / det;
        float C = fw[0] - A * fx[0] - B * fy[0];
        // 넓힌 픽셀 [x-m, x+1+m] x [y-m, y+1+m] 안에서 가장 가까운(큰) 1/w. 단 면의 꼭짓점 중 가장 가까운 값을 넘지 않게
        float offNear = Math.max(A, 0f) + Math.max(B, 0f) + TEST_MARGIN * (Math.abs(A) + Math.abs(B));
        // 변마다 edge(x, y) = ea*x + eb*y + ec (안쪽 >= 0). 넓힌 픽셀이 조금이라도 안쪽인지 = 가장 유리한 모서리에서 >= 0
        float[] ea = EA, eb = EB, ec = EC;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float ea0 = -(fy[j] - fy[i]) * sgn, eb0 = (fx[j] - fx[i]) * sgn;
            float ce = -(ea0 * fx[i] + eb0 * fy[i]);
            ea[i] = ea0;
            eb[i] = eb0;
            ec[i] = ce + Math.max(ea0, 0f) + Math.max(eb0, 0f) + TEST_MARGIN * (Math.abs(ea0) + Math.abs(eb0));
        }
        for (int y = ay; y <= by; y++) {
            float lo = ax, hi = bx;
            for (int i = 0; i < 4 && lo <= hi; i++) {
                float ea0 = ea[i], r = eb[i] * y + ec[i]; // ea0*x + r >= 0
                // 경계 픽셀을 빼먹지 않도록 1/1000 픽셀 더 바깥까지
                if (ea0 > 1e-12f) lo = Math.max(lo, -r / ea0 - 1e-3f);
                else if (ea0 < -1e-12f) hi = Math.min(hi, -r / ea0 + 1e-3f);
                else if (r < 0) hi = -1;
            }
            int xs = (int) Math.ceil(lo), xe = (int) Math.floor(hi);
            if (xs < ax) xs = ax;
            if (xe > bx) xe = bx;
            if (xs > xe) continue;
            int row = y * W;
            for (int x = xs; x <= xe; x++) {
                float iw = A * x + B * y + C + offNear;
                if (iw > nearest) iw = nearest;
                if (b0[row + x] <= iw * 1.0005f) {
                    if (!debugMarking) return false;
                    DEBUG_FAIL[row + x] = true;
                }
            }
        }
        return true;
    }

    /** 진단(벤치마크): 가림 버퍼를 PGM 그림으로 (밝을수록 가까움, 0 = 가리개 없음) */
    public static void debugDump(java.nio.file.Path file) {
        try {
            byte[] head = ("P5\n" + W + " " + h + "\n255\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            byte[] px = new byte[W * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < W; x++) {
                float v = buf[y * W + x];
                // 1/w → 거리. 0..256 블록을 255..1 로
                int g = v <= 0 ? 0 : Math.max(1, 255 - (int) Math.min(254f, (1f / v)));
                px[(h - 1 - y) * W + x] = (byte) g; // 화면은 아래가 y=0
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            out.write(head);
            out.write(px);
            java.nio.file.Files.write(file, out.toByteArray());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** 진단(벤치마크): 상자가 화면에서 얼마나 가려졌는지 글로 */
    public static String debugCoverage(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (!active) return "off";
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        float nearest = 0f;
        for (int i = 0; i < 8; i++) {
            float x = (i & 1) == 0 ? x0 : x1, y = (i & 2) == 0 ? y0 : y1, z = (i & 4) == 0 ? z0 : z1;
            float w = VP.m03() * x + VP.m13() * y + VP.m23() * z + VP.m33();
            if (w <= NEAR_W) return "near";
            float iw = 1f / w;
            float sx = ((VP.m00() * x + VP.m10() * y + VP.m20() * z + VP.m30()) * iw * 0.5f + 0.5f) * W;
            float sy = ((VP.m01() * x + VP.m11() * y + VP.m21() * z + VP.m31()) * iw * 0.5f + 0.5f) * h;
            minX = Math.min(minX, sx); maxX = Math.max(maxX, sx); minY = Math.min(minY, sy); maxY = Math.max(maxY, sy);
            nearest = Math.max(nearest, iw);
        }
        if (maxX < 0 || maxY < 0 || minX > W || minY > h) return String.format(java.util.Locale.ROOT, "offscreen x%.0f..%.0f y%.0f..%.0f", minX, maxX, minY, maxY);
        int ax = Math.max(0, (int) Math.floor(minX) - 1), bx = Math.min(W - 1, (int) Math.floor(maxX) + 1);
        int ay = Math.max(0, (int) Math.floor(minY) - 1), by = Math.min(h - 1, (int) Math.floor(maxY) + 1);
        float need = nearest * 1.0005f;
        int cov = 0, any = 0, tot = 0;
        for (int y = ay; y <= by; y++) for (int x = ax; x <= bx; x++) {
            tot++;
            float v = buf[y * W + x];
            if (v > need) cov++;
            if (v > 0) any++;
        }
        return String.format(java.util.Locale.ROOT, "rect %dx%d 가림 %d%% 가리개있음 %d%% dist %.0f", bx - ax + 1, by - ay + 1, 100 * cov / tot, 100 * any / tot, 1f / nearest);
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
            // 카메라에서 볼 때 이 조각 "뒤쪽"에 있는 이웃만 (앞쪽 이웃은 이 조각보다 먼저 가려야 할 것이 없음)
            if (d[0] > 0 ? x + 16 <= 0 : d[0] < 0 ? x >= 0 : false) continue;
            if (d[1] < 0 && y >= 0) continue;
            if (d[2] > 0 ? z + 16 <= 0 : d[2] < 0 ? z >= 0 : false) continue;
            int nx = sx + d[0], ny = sy + d[1], nz = sz + d[2];
            long key = net.minecraft.core.SectionPos.asLong(nx, ny, nz);
            if (!SOLID_DONE.add(key)) continue;
            float bx = x + d[0] * 16, by = y + d[1] * 16, bz = z + d[2] * 16;
            if (!fullySolid(level, nx, ny, nz)) continue;
            drawBox0(bx, by, bz, bx + 16, by + 16, bz + 16);
        }
        if (TIMING) { long d = System.nanoTime() - t; timeNs += d; neighborNs += d; }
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
        { long d = System.nanoTime() - t; timeNs += d; drawNs += d; }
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
