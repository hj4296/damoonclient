package net.damoon.iridium.terrain;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * 지형 조각을 만들 때(청크 빌드 스레드) 사각형을 면 방향별로 다시 늘어놓습니다.
 * 축에 딱 맞는 면(블록 대부분의 면)과 45도로 세워진 면(풀·꽃·묘목 같은 X자 모양)은 방향을 정하고,
 * 그 밖의 비스듬한 면(경사진 물·회전된 모델 등)은 "방향 없음"으로 둬서 항상 그립니다.
 * 면의 앞쪽은 정점 순서(반시계)로 정해지므로, 카메라가 그 면의 뒤쪽에 있으면 그래픽 카드가 어차피 버리는 면입니다.
 */
public final class FaceSorter {
    private FaceSorter() {}

    private static final float EPS = 1.0e-4f;

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        byte[] group = new byte[4096];
        long tmp;
        int tmpSize;

        long tmp(int size) {
            if (size > tmpSize) {
                if (tmp != 0) MemoryUtil.nmemFree(tmp);
                tmpSize = Math.max(size, tmpSize * 2);
                tmp = MemoryUtil.nmemAlloc(tmpSize);
            }
            return tmp;
        }
    }

    /** 정렬하고 방향별 범위를 돌려줌. 사각형 모드가 아니거나 위치 정보가 없으면 null */
    public static FaceData sort(MeshData mesh) {
        MeshData.DrawState state = mesh.drawState();
        if (state.mode() != VertexFormat.Mode.QUADS) return null;
        VertexFormat format = state.format();
        int posOffset = format.getOffset(VertexFormatElement.POSITION);
        if (posOffset < 0) return null;
        int stride = format.getVertexSize();
        int quads = state.vertexCount() / 4;
        if (quads == 0) return null;
        ByteBuffer buf = mesh.vertexBuffer();
        long base = MemoryUtil.memAddress(buf);
        int quadBytes = stride * 4;
        if ((long) quads * quadBytes > buf.capacity()) return null;

        Scratch s = SCRATCH.get();
        if (s.group.length < quads) s.group = new byte[Math.max(quads, s.group.length * 2)];
        byte[] group = s.group;
        int[] count = new int[FaceData.GROUPS];
        FaceData fd = new FaceData();
        float[] plane = fd.plane;
        plane[0] = plane[2] = plane[4] = Float.POSITIVE_INFINITY; // + 방향: 가장 작은 평면
        plane[1] = plane[3] = plane[5] = Float.NEGATIVE_INFINITY; // - 방향: 가장 큰 평면
        for (int i = 6; i < plane.length; i++) plane[i] = Float.POSITIVE_INFINITY; // 대각선: (sx*x + sz*z) 가장 작은 값
        float[] bounds = fd.bounds;
        for (int g = 0; g < FaceData.GROUPS; g++) {
            bounds[g * 6] = bounds[g * 6 + 1] = bounds[g * 6 + 2] = Float.POSITIVE_INFINITY;
            bounds[g * 6 + 3] = bounds[g * 6 + 4] = bounds[g * 6 + 5] = Float.NEGATIVE_INFINITY;
        }

        for (int q = 0; q < quads; q++) {
            long v = base + (long) q * quadBytes + posOffset;
            float x0 = MemoryUtil.memGetFloat(v), y0 = MemoryUtil.memGetFloat(v + 4), z0 = MemoryUtil.memGetFloat(v + 8);
            v += stride;
            float x1 = MemoryUtil.memGetFloat(v), y1 = MemoryUtil.memGetFloat(v + 4), z1 = MemoryUtil.memGetFloat(v + 8);
            v += stride;
            float x2 = MemoryUtil.memGetFloat(v), y2 = MemoryUtil.memGetFloat(v + 4), z2 = MemoryUtil.memGetFloat(v + 8);
            v += stride;
            float x3 = MemoryUtil.memGetFloat(v), y3 = MemoryUtil.memGetFloat(v + 4), z3 = MemoryUtil.memGetFloat(v + 8);

            // 두 대각선의 외적 = 면의 법선 방향 (사각형이 삼각형처럼 접혀 있어도 맞음)
            float ax = x2 - x0, ay = y2 - y0, az = z2 - z0;
            float bx = x3 - x1, by = y3 - y1, bz = z3 - z1;
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;

            int g = FaceData.UNASSIGNED;
            if (Math.abs(x1 - x0) < EPS && Math.abs(x2 - x0) < EPS && Math.abs(x3 - x0) < EPS && nx != 0) {
                if (nx > 0) { g = FaceData.POS_X; plane[0] = Math.min(plane[0], x0); }
                else { g = FaceData.NEG_X; plane[1] = Math.max(plane[1], x0); }
            } else if (Math.abs(y1 - y0) < EPS && Math.abs(y2 - y0) < EPS && Math.abs(y3 - y0) < EPS && ny != 0) {
                if (ny > 0) { g = FaceData.POS_Y; plane[2] = Math.min(plane[2], y0); }
                else { g = FaceData.NEG_Y; plane[3] = Math.max(plane[3], y0); }
            } else if (Math.abs(z1 - z0) < EPS && Math.abs(z2 - z0) < EPS && Math.abs(z3 - z0) < EPS && nz != 0) {
                if (nz > 0) { g = FaceData.POS_Z; plane[4] = Math.min(plane[4], z0); }
                else { g = FaceData.NEG_Z; plane[5] = Math.max(plane[5], z0); }
            } else if (nx != 0 && nz != 0) {
                // 세워진 대각선 면: 네 점 모두 sx*x + sz*z 값이 같으면 평면이 y축과 나란하고 법선이 (sx, 0, sz) 방향
                float sx = nx > 0 ? 1 : -1, sz = nz > 0 ? 1 : -1;
                float d0 = sx * x0 + sz * z0;
                if (Math.abs(sx * x1 + sz * z1 - d0) < EPS && Math.abs(sx * x2 + sz * z2 - d0) < EPS && Math.abs(sx * x3 + sz * z3 - d0) < EPS
                        && Math.abs(Math.abs(nx) - Math.abs(nz)) <= 1.0e-3f * Math.abs(nx)) {
                    g = nx > 0 ? (nz > 0 ? FaceData.DIAG_PP : FaceData.DIAG_PM) : (nz > 0 ? FaceData.DIAG_MP : FaceData.DIAG_MM);
                    plane[g - 1] = Math.min(plane[g - 1], d0);
                }
            }
            group[q] = (byte) g;
            count[g]++;
            int bi = g * 6;
            bounds[bi] = Math.min(bounds[bi], Math.min(Math.min(x0, x1), Math.min(x2, x3)));
            bounds[bi + 1] = Math.min(bounds[bi + 1], Math.min(Math.min(y0, y1), Math.min(y2, y3)));
            bounds[bi + 2] = Math.min(bounds[bi + 2], Math.min(Math.min(z0, z1), Math.min(z2, z3)));
            bounds[bi + 3] = Math.max(bounds[bi + 3], Math.max(Math.max(x0, x1), Math.max(x2, x3)));
            bounds[bi + 4] = Math.max(bounds[bi + 4], Math.max(Math.max(y0, y1), Math.max(y2, y3)));
            bounds[bi + 5] = Math.max(bounds[bi + 5], Math.max(Math.max(z0, z1), Math.max(z2, z3)));
        }

        int[] start = fd.start;
        start[0] = 0;
        for (int g = 0; g < FaceData.GROUPS; g++) start[g + 1] = start[g] + count[g];

        // 이미 순서대로면 복사하지 않음
        boolean sorted = true;
        for (int q = 1; q < quads && sorted; q++) if (group[q] < group[q - 1]) sorted = false;
        if (!sorted) {
            long tmp = s.tmp(quads * quadBytes);
            int[] cursor = new int[FaceData.GROUPS];
            System.arraycopy(start, 0, cursor, 0, FaceData.GROUPS);
            for (int q = 0; q < quads; q++) {
                int dst = cursor[group[q]]++;
                MemoryUtil.memCopy(base + (long) q * quadBytes, tmp + (long) dst * quadBytes, quadBytes);
            }
            MemoryUtil.memCopy(tmp, base, (long) quads * quadBytes);
        }
        return fd;
    }
}
