package net.damoon.iridium.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import net.damoon.iridium.IridiumConfig;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 엔티티 윤곽선(발광 효과) 타겟에 무언가 그려졌는지 따라가는 곳.
 *
 * 바닐라는 발광 엔티티가 하나도 없어도 매 프레임 윤곽선 타겟 전체를 화면에 섞음(화면 크기 사각형 한 번, 픽셀마다 텍스처 읽기·섞기).
 * 타겟이 투명(알파 0)으로 지워진 뒤 아무것도 그려지지 않았다면 섞어도 화면이 그대로라서, 그때만 섞기를 건너뜀.
 * 타겟을 바꾸는 모든 길(렌더 패스·지우기·텍스처 쓰기·복사)을 지켜보므로, 그려진 게 남아 있으면 바닐라처럼 섞음.
 */
public final class OutlineTracker {
    private OutlineTracker() {}

    /** 셰이더 모드는 윤곽선을 따로 다룰 수 있어서 손대지 않음 */
    private static final boolean SHADER_MOD = FabricLoader.getInstance().isModLoaded("iris") || FabricLoader.getInstance().isModLoaded("oculus");

    /** 지금 레벨 렌더러의 윤곽선 타겟 */
    public static RenderTarget target;
    /** dirty 가 가리키는 텍스처 (타겟을 다시 만들면 바뀜) */
    public static GpuTexture tracked;
    /** 마지막으로 투명하게 지운 뒤 무언가 그려졌을 수 있음 */
    public static boolean dirty;
    /** 측정용: 건너뛴 횟수 */
    public static long skipped;

    public static boolean active() {
        return !SHADER_MOD && IridiumConfig.INSTANCE.enabled;
    }

    private static boolean isOutline(GpuTexture texture) {
        RenderTarget t = target;
        return texture != null && t != null && texture == t.getColorTexture();
    }

    /** 타겟에 그렸거나 썼음 */
    public static void written(GpuTexture texture) {
        if (isOutline(texture)) { tracked = texture; dirty = true; }
    }

    /** 타겟을 지웠음: 알파가 0이면 섞어도 화면이 그대로 */
    public static void cleared(GpuTexture texture, int argb) {
        if (isOutline(texture)) { tracked = texture; dirty = (argb >>> 24) != 0; }
    }
}
