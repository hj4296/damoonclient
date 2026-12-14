package net.damoon.iridium.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** 몹 모델 큐브: 뒷면을 빼고 직접 썼으면 true (false면 원래대로 그려야 함) */
public interface CubeCull {
    boolean iridium$tryCompile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color);
}
