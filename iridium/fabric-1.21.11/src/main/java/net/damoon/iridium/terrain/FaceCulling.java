package net.damoon.iridium.terrain;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;

import java.util.function.BiConsumer;

/** 그릴 때(렌더 스레드): 카메라 위치로 보일 수 있는 면 묶음만 골라 범위를 만듦 */
public final class FaceCulling {
    private FaceCulling() {}

    /** 카메라 위치 오차 여유 (화면 흔들림 등). 이만큼 더 넉넉하게 그림 */
    private static final double MARGIN = 0.125;

    /** 지난 프레임에 건너뛴 사각형 수 / 그린 사각형 수 (설정 화면 표시용) */
    public static long skippedQuads, drawnQuads, lastSkippedQuads, lastDrawnQuads;

    /** 지난 프레임의 그릴 목록을 다시 쓴 프레임: 통계도 지난 값 그대로 */
    public static void reuseStats() {
        skippedQuads = lastSkippedQuads;
        drawnQuads = lastDrawnQuads;
    }

    public static void newFrame() {
        lastSkippedQuads = skippedQuads;
        lastDrawnQuads = drawnQuads;
        skippedQuads = 0;
        drawnQuads = 0;
    }

    public static int visibleMask(FaceData fd, double rx, double ry, double rz) {
        float[] p = fd.plane;
        int m = 1;
        if (rx > p[0] - MARGIN) m |= 1 << FaceData.POS_X;
        if (rx < p[1] + MARGIN) m |= 1 << FaceData.NEG_X;
        if (ry > p[2] - MARGIN) m |= 1 << FaceData.POS_Y;
        if (ry < p[3] + MARGIN) m |= 1 << FaceData.NEG_Y;
        if (rz > p[4] - MARGIN) m |= 1 << FaceData.POS_Z;
        if (rz < p[5] + MARGIN) m |= 1 << FaceData.NEG_Z;
        // 대각선 면: 카메라의 (sx*x + sz*z) 가 면들의 가장 작은 값보다 크면 앞면이 보일 수 있음. 두 축을 더하므로 여유도 두 배
        double pp = rx + rz, pm = rx - rz;
        if (pp > p[FaceData.DIAG_PP - 1] - 2 * MARGIN) m |= 1 << FaceData.DIAG_PP;
        if (-pp > p[FaceData.DIAG_MM - 1] - 2 * MARGIN) m |= 1 << FaceData.DIAG_MM;
        if (pm > p[FaceData.DIAG_PM - 1] - 2 * MARGIN) m |= 1 << FaceData.DIAG_PM;
        if (-pm > p[FaceData.DIAG_MP - 1] - 2 * MARGIN) m |= 1 << FaceData.DIAG_MP;
        return m;
    }

    /**
     * 가림 컬링을 묶음 단위로: mask 에서 지금까지 그린 가리개에 완전히 가려진 묶음을 뺌.
     * @param ox,oy,oz 조각 원점의 카메라 기준 좌표
     */
    public static int occlusionMask(FaceData fd, int mask, float ox, float oy, float oz) {
        if (!OcclusionCuller.active()) return mask;
        float[] b = fd.bounds;
        int[] s = fd.start;
        for (int g = 0; g < FaceData.GROUPS; g++) {
            if ((mask & (1 << g)) == 0 || s[g] == s[g + 1]) continue;
            int i = g * 6;
            // 정점 상자를 조금 넓혀 검사 (부동소수 오차)
            if (OcclusionCuller.occludedGroup(ox + b[i] - 0.05f, oy + b[i + 1] - 0.05f, oz + b[i + 2] - 0.05f,
                    ox + b[i + 3] + 0.05f, oy + b[i + 4] + 0.05f, oz + b[i + 5] + 0.05f)) {
                mask &= ~(1 << g);
            }
        }
        return mask;
    }

    /**
     * 보이는 묶음들을 이어 붙인 그리기 범위 (사각형 단위 → 인덱스 단위로 변환해서 first/count 에 담음).
     * @return 범위 개수 (0이면 그릴 것 없음)
     */
    public static int ranges(FaceData fd, int mask, int[] first, int[] count) {
        int[] s = fd.start;
        int n = 0;
        int runStart = -1, runEnd = -1;
        for (int g = 0; g < FaceData.GROUPS; g++) {
            int a = s[g], b = s[g + 1];
            if (a == b) continue; // 빈 묶음은 앞뒤 범위를 끊지 않음
            if ((mask & (1 << g)) != 0) {
                if (runStart < 0) runStart = a;
                runEnd = b;
            } else {
                skippedQuads += b - a;
                if (runStart >= 0) {
                    first[n] = runStart * 6;
                    count[n] = (runEnd - runStart) * 6;
                    drawnQuads += runEnd - runStart;
                    n++;
                    runStart = -1;
                }
            }
        }
        if (runStart >= 0) {
            first[n] = runStart * 6;
            count[n] = (runEnd - runStart) * 6;
            drawnQuads += runEnd - runStart;
            n++;
        }
        return n;
    }

    /** 범위가 여러 개인 그리기: 유니폼 올리기는 원래대로 하고, 그릴 범위를 함께 들고 감 (GlCommandEncoderMixin 이 한 번에 그림) */
    public static final class MultiDraw implements BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> {
        private final BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> uniforms;
        public final int[] first;
        public final int[] count;
        public final int n;

        public MultiDraw(BiConsumer<GpuBufferSlice[], RenderPass.UniformUploader> uniforms, int[] first, int[] count, int n) {
            this.uniforms = uniforms;
            this.first = first;
            this.count = count;
            this.n = n;
        }

        @Override
        public void accept(GpuBufferSlice[] slices, RenderPass.UniformUploader uploader) {
            if (uniforms != null) uniforms.accept(slices, uploader);
        }
    }
}
