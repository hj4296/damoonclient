package net.damoon.iridium.terrain;

/** SectionCompiler.Results, CompiledSectionMesh 에 붙여 두는 가리개 상자 (OccluderBoxes) */
public interface OccluderHolder {
    int[] iridium$occluders();

    void iridium$setOccluders(int[] boxes);
}
