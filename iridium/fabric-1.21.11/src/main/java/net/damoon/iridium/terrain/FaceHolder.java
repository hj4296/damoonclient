package net.damoon.iridium.terrain;

/** MeshData, SectionBuffers 에 붙여 두는 면 방향 정보 */
public interface FaceHolder {
    FaceData iridium$faces();

    void iridium$setFaces(FaceData faces);
}
