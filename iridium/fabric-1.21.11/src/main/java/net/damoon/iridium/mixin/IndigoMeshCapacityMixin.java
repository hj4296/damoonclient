package net.damoon.iridium.mixin;

import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Fabric API의 기본 렌더러(Indigo)는 아이템 그리기 상태의 층마다 메시 버퍼를 사각형 8개 크기(약 1.2KB)로 미리 만듦.
 * 1.21.11은 몹마다 프레임마다 그리기 상태를 새로 만들고, 사람형 몹은 손·머리 아이템 상태가 3개라서 몹이 많으면 이 배열이 메모리 할당의 대부분이 됨
 * (메모리 정리(GC) 멈춤 → 끊김). 거의 모든 아이템은 이 버퍼에 사각형을 하나도 넣지 않으므로 처음 크기를 사각형 1개로 줄임.
 * 더 필요하면 원래 코드가 두 배씩 늘리므로 결과는 같음. Indigo가 없으면(다른 렌더러) 적용하지 않음.
 */
@Pseudo
@Mixin(targets = "net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableMeshImpl")
public abstract class IndigoMeshCapacityMixin {
    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 8), require = 0)
    private int iridium$oneQuad(int quads) {
        return 1;
    }
}
