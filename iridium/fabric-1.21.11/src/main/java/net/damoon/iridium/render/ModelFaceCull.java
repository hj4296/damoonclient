package net.damoon.iridium.render;

import net.damoon.iridium.IridiumConfig;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * 몹·상자 모델 뒷면 건너뛰기.
 *
 * 바닐라는 모델 큐브의 6면을 모두 정점 버퍼에 쓰고, 뒷면을 버리는(cull) 렌더 타입이면 그래픽 카드가 카메라 반대쪽 면을 버림.
 * 그 면은 화면에 한 픽셀도 안 나오므로, 같은 기준(실제 투영 행렬로 구한 눈 위치에서 본 면의 감김 방향)으로 미리 판단해서 쓰지 않음.
 * 정점 쓰기·정점 셰이더 일이 절반쯤 줄어듦. 판단이 애매한 면(눈이 면 평면에 아주 가까움)은 항상 씀.
 *
 * 월드를 그리는 동안, 몹 모델을 그 몹의 렌더 타입으로 그리는 호출(윤곽선·부서짐 표시 제외)에서만 씀.
 */
public final class ModelFaceCull {
    private ModelFaceCull() {}

    /** 이 거리(블록)보다 확실히 뒤쪽일 때만 뺌 (부동소수 오차 여유) */
    private static final float MARGIN = 1.0e-3f;

    /** 지금 그리는 호출에서 써도 되는지: 이 스레드일 때만 (다른 스레드의 모델 그리기는 그대로) */
    private static Thread cullThread;
    /** 월드를 그리는 중이고 눈 위치를 구했음 */
    private static boolean frameValid;
    /** 카메라 기준 좌표(엔티티 그리기 좌표)에서 실제 눈 위치 (화면 흔들림 포함) */
    private static float eyeX, eyeY, eyeZ;
    private static final Matrix4f TMP = new Matrix4f();
    private static final Vector3f SCRATCH = new Vector3f();
    private static final float[] CORNERS = new float[3 * 64];

    /** 측정용 */
    public static long culledQuads, keptQuads;

    /** 월드 그리기 시작: 엔티티 그리기에 쓰는 실제 행렬로 눈 위치를 구함 */
    public static void beginWorld(Matrix4fc projection, Matrix4fc modelView) {
        frameValid = false;
        if (!IridiumConfig.INSTANCE.entityFaceCullingActive()) return;
        Matrix4f m = TMP.set(projection).mul(modelView);
        // 표준 원근 투영의 행렬식은 음수: 양수면 거울처럼 뒤집힌 화면이라 감김 방향이 반대 → 쓰지 않음
        if (!(m.determinant() < 0)) return;
        m.invert();
        // 투영 중심(눈) = 역행렬의 세 번째 열 (클립 좌표 x=y=w=0 인 점)
        float w = m.m23();
        if (!(Math.abs(w) > 1e-12f)) return; // 평행 투영
        eyeX = m.m20() / w;
        eyeY = m.m21() / w;
        eyeZ = m.m22() / w;
        if (!Float.isFinite(eyeX) || !Float.isFinite(eyeY) || !Float.isFinite(eyeZ)) return;
        frameValid = true;
    }

    public static void endWorld() {
        frameValid = false;
    }

    /** 몹 렌더 타입으로 모델을 그리는 동안 (cull = 그 렌더 타입이 뒷면을 버리는지) */
    public static Thread begin(boolean cull) {
        Thread prev = cullThread;
        cullThread = cull && frameValid ? Thread.currentThread() : null;
        return prev;
    }

    public static void end(Thread prev) {
        cullThread = prev;
    }

    public static boolean active() {
        return cullThread != null && cullThread == Thread.currentThread();
    }

    /** 큐브의 서로 다른 모서리 위치와, 면마다 네 꼭짓점이 몇 번째 모서리인지 (처음 그릴 때 한 번 만듦) */
    public static final class Corners {
        final ModelPart.Polygon[] built;
        final float[] pos;
        final byte[] index;
        final int count;

        private Corners(ModelPart.Polygon[] polygons, float[] pos, byte[] index, int count) {
            this.built = polygons.clone();
            this.pos = pos;
            this.index = index;
            this.count = count;
        }

        /** 만든 뒤 면 배열이 바뀌었으면(다른 모드가 고침) 다시 만듦 */
        public boolean matches(ModelPart.Polygon[] polygons) {
            if (polygons.length != built.length) return false;
            for (int i = 0; i < polygons.length; i++) if (polygons[i] != built[i]) return false;
            return true;
        }

        /** 네 꼭짓점 면이 아니면 null (바닐라 방식으로 그림) */
        public static Corners build(ModelPart.Polygon[] polygons) {
            float[] pos = new float[3 * Math.min(64, polygons.length * 4)];
            byte[] index = new byte[polygons.length * 4];
            int count = 0;
            for (int p = 0; p < polygons.length; p++) {
                if (polygons[p] == null) return null;
                ModelPart.Vertex[] vs = polygons[p].vertices();
                if (vs == null || vs.length != 4) return null;
                for (ModelPart.Vertex vt : vs) if (vt == null) return null;
                for (int j = 0; j < 4; j++) {
                    float x = vs[j].worldX(), y = vs[j].worldY(), z = vs[j].worldZ();
                    int found = -1;
                    for (int c = 0; c < count; c++) {
                        if (Float.floatToRawIntBits(pos[3 * c]) == Float.floatToRawIntBits(x)
                                && Float.floatToRawIntBits(pos[3 * c + 1]) == Float.floatToRawIntBits(y)
                                && Float.floatToRawIntBits(pos[3 * c + 2]) == Float.floatToRawIntBits(z)) { found = c; break; }
                    }
                    if (found < 0) {
                        if (3 * count >= pos.length) return null;
                        found = count++;
                        pos[3 * found] = x; pos[3 * found + 1] = y; pos[3 * found + 2] = z;
                    }
                    index[p * 4 + j] = (byte) found;
                }
            }
            return new Corners(polygons, pos, index, count);
        }
    }

    /**
     * 바닐라 ModelPart.Cube.compile 과 같은 정점을 같은 순서로 쓰되, 확실한 뒷면은 건너뜀.
     * 위치는 모서리마다 한 번만 변환(같은 입력이라 결과도 같음).
     */
    public static void compile(Corners c, ModelPart.Polygon[] polygons, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                               com.mojang.blaze3d.vertex.VertexConsumer consumer, int light, int overlay, int color) {
        Matrix4f m = pose.pose();
        Vector3f v = SCRATCH;
        float[] w = CORNERS;
        float[] src = c.pos;
        for (int i = 0; i < c.count; i++) {
            m.transformPosition(src[3 * i], src[3 * i + 1], src[3 * i + 2], v);
            w[3 * i] = v.x; w[3 * i + 1] = v.y; w[3 * i + 2] = v.z;
        }
        byte[] idx = c.index;
        float ex = eyeX, ey = eyeY, ez = eyeZ;
        for (int p = 0; p < polygons.length; p++) {
            int a = 3 * idx[p * 4], b = 3 * idx[p * 4 + 1], d = 3 * idx[p * 4 + 2], e = 3 * idx[p * 4 + 3];
            float x0 = w[a], y0 = w[a + 1], z0 = w[a + 2];
            float ux = w[b] - x0, uy = w[b + 1] - y0, uz = w[b + 2] - z0;
            float vx = w[d] - x0, vy = w[d + 1] - y0, vz = w[d + 2] - z0;
            float tx = w[e] - x0, ty = w[e + 1] - y0, tz = w[e + 2] - z0;
            float qx = ex - x0, qy = ey - y0, qz = ez - z0;
            // 삼각형 (0,1,2), (0,2,3) 의 감김 방향 노멀 (그래픽 카드는 반시계 = 앞면)
            float n1x = uy * vz - uz * vy, n1y = uz * vx - ux * vz, n1z = ux * vy - uy * vx;
            float n2x = vy * tz - vz * ty, n2y = vz * tx - vx * tz, n2z = vx * ty - vy * tx;
            float d1 = n1x * qx + n1y * qy + n1z * qz;
            float d2 = n2x * qx + n2y * qy + n2z * qz;
            float l1 = (float) Math.sqrt(n1x * n1x + n1y * n1y + n1z * n1z);
            float l2 = (float) Math.sqrt(n2x * n2x + n2y * n2y + n2z * n2z);
            if (d1 < -MARGIN * l1 && d2 < -MARGIN * l2) {
                culledQuads++;
                continue;
            }
            keptQuads++;
            ModelPart.Polygon polygon = polygons[p];
            Vector3f n = pose.transformNormal(polygon.normal(), v);
            float nx = n.x(), ny = n.y(), nz = n.z();
            ModelPart.Vertex[] vs = polygon.vertices();
            for (int j = 0; j < 4; j++) {
                int k = 3 * idx[p * 4 + j];
                ModelPart.Vertex vert = vs[j];
                consumer.addVertex(w[k], w[k + 1], w[k + 2], color, vert.u(), vert.v(), overlay, light, nx, ny, nz);
            }
        }
    }
}
