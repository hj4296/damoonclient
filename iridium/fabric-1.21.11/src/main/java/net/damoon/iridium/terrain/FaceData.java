package net.damoon.iridium.terrain;

/**
 * 지형 조각(16x16x16) 한 층의 면을 방향별로 모아 둔 정보.
 * 정점 버퍼 안의 사각형 순서: [방향 없음][+X][-X][+Y][-Y][+Z][-Z][대각선 4방향]
 * start[g] ~ start[g+1] 이 g번 묶음의 사각형 범위.
 * plane[g-1]: 그 방향 면들이 놓인 평면 좌표 중 카메라 쪽으로 가장 불리한 값 (조각 원점 기준)
 *   +방향 묶음은 가장 작은 값, -방향 묶음은 가장 큰 값. 카메라가 이 값보다 앞에 있어야 그 묶음의 면이 하나라도 보임.
 */
public final class FaceData {
    public static final int UNASSIGNED = 0, POS_X = 1, NEG_X = 2, POS_Y = 3, NEG_Y = 4, POS_Z = 5, NEG_Z = 6;
    /** 세워진 대각선 면 (풀·꽃·묘목처럼 X자로 놓인 면). 법선 (x, z) 부호: ++ / -- / +- / -+ */
    public static final int DIAG_PP = 7, DIAG_MM = 8, DIAG_PM = 9, DIAG_MP = 10, GROUPS = 11;

    public final int[] start = new int[GROUPS + 1];
    /** 묶음 g(1..10)의 기준값: 축 방향은 평면 좌표, 대각선은 (sx*x + sz*z) 중 가장 작은 값. plane[g-1] */
    public final float[] plane = new float[GROUPS - 1];
    /** 묶음 g 의 정점이 들어 있는 상자 (조각 원점 기준): bounds[g*6 .. g*6+5] = minX, minY, minZ, maxX, maxY, maxZ. 가림 컬링을 묶음 단위로 함 */
    public final float[] bounds = new float[GROUPS * 6];
    /** 정점 위치를 구역(8x4x8 조각) 원점 기준으로 바꿔 둠 → 구역 버퍼에 올려 한 번에 그림 (RegionRenderer) */
    public boolean baked;
}
