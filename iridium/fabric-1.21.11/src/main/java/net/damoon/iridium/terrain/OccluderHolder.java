package net.damoon.iridium.terrain;

/** SectionCompiler.Results, CompiledSectionMesh 에 붙여 두는 가리개 상자 (OccluderBoxes) */
public interface OccluderHolder {
    int[] iridium$occluders();

    void iridium$setOccluders(int[] boxes);

    /** 반투명·실 층 정점이 들어 있는 상자 (조각 원점 기준, OccluderBoxes.layerBounds 형식). 없으면 null */
    float[] iridium$layerBounds();

    void iridium$setLayerBounds(float[] bounds);
}
