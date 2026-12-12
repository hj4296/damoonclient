package net.damoon.core;

import com.mojang.blaze3d.pipeline.RenderTarget;
//#if MC >= 1.17
import com.mojang.blaze3d.pipeline.TextureTarget;
//#endif
//#if MC >= 26.4
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
//#elseif MC >= 26.3
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.Optional;
//#elseif MC >= 26.2
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.Optional;
//#elseif MC >= 1.21.11
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.OptionalInt;
//#elseif MC >= 1.21.5
import com.mojang.blaze3d.textures.FilterMode;
//#endif
import net.damoon.core.common.Damoon;
import net.damoon.core.common.RenderScale;
import net.minecraft.client.Minecraft;
//#if MC < 1.21.5
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
//#endif

/**
 * 렌더 해상도 자동 조절 (패브릭): 월드를 그리는 동안만 게임의 "화면 버퍼"를 우리가 만든 작은 버퍼로 바꿔 두고,
 * 다 그리면 원래 화면 버퍼에 부드럽게 늘려 붙임. 그 뒤 HUD·채팅·메뉴는 원래 해상도로 그려져서 또렷함.
 * 배율은 공통 코드(RenderScale)가 FPS를 보고 정함.
 */
public final class RenderScaler {
    private static RenderTarget scaled, main;
    private static boolean active, broken;
    private static int sw, sh;

    private RenderScaler() {}

    /** 월드를 그리는 동안 쓸 작은 버퍼 (아니면 null) — Minecraft.getMainRenderTarget 이 이것을 돌려줌 */
    public static RenderTarget target() {
        return active ? scaled : null;
    }

    public static boolean active() {
        return active;
    }

    public static int width() {
        return sw;
    }

    public static int height() {
        return sh;
    }

    /** GameRenderer.render 안에서 renderLevel 바로 앞 */
    public static void begin(Minecraft mc) {
        if (active || broken) return;
        float s = RenderScale.frame();
        if (s >= 0.999f) {
            free();
            return;
        }
        try {
            RenderTarget m = mc.getMainRenderTarget();
            int w = m.width, h = m.height;
            if (w <= 8 || h <= 8) return;
            int tw = RenderScale.size(w, s), th = RenderScale.size(h, s);
            if (tw >= w && th >= h) return;
//#if MC < 1.21.5
            // 투명한 것을 따로 그리는 '화려함' 그래픽에서는 게임이 원래 화면 버퍼를 따로 붙잡고 있어서 건너뜀
            if (fabulous(mc)) return;
//#endif
            if (scaled == null || scaled.width != tw || scaled.height != th) {
                free();
                scaled = create(tw, th);
            }
            main = m;
            sw = tw;
            sh = th;
            active = true;
//#if MC < 1.21.5
            scaled.bindWrite(true);
//#endif
        } catch (Throwable t) {
            fail(t);
        }
    }

//#if MC < 1.21.5
    private static int handChecks;
//#endif

    /**
     * 손을 그리기 직전 (1.21.5 전, 화면 버퍼를 직접 묶는 버전): 월드를 그리는 사이 다른 버퍼나 창 크기의 그리는 영역으로
     * 바뀌어 있으면 손이 작은 버퍼 밖에 그려져 사라지므로, 작은 버퍼와 그 크기로 다시 맞춤.
     * 원래 게임도 손을 그리기 바로 앞에서 깊이를 지우므로 같은 일을 한 번 더 함
     */
    public static void beforeHand() {
//#if MC < 1.21.5
        if (!active) return;
        try {
            if (handChecks < 3) {
                handChecks++;
                int[] vp = new int[4];
                GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
                int fb = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
                Damoon.log("렌더 해상도: 손 그리기 직전 버퍼 " + fb + (fb == scaled.frameBufferId ? "(작은 버퍼)" : "(다른 버퍼)")
                        + ", 그리는 영역 " + vp[2] + "x" + vp[3] + " (작은 버퍼 " + sw + "x" + sh + ")", null);
            }
            scaled.bindWrite(true);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        } catch (Throwable t) {
            fail(t);
        }
//#endif
    }

    /** renderLevel 바로 뒤: 원래 화면 버퍼로 되돌리고 늘려 붙임 */
    public static void end(Minecraft mc) {
        if (!active) return;
        active = false;
        try {
//#if MC < 1.21.5
            int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scaled.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, sw, sh, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            main.bindWrite(true);
//#elseif MC >= 26.4
            // 원래 게임의 blitAndBlendToTexture 와 같은 순서, 다만 섞지 않고 부드럽게(선형) 늘림
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "damoon render scale", RenderPassLayouts.COLOR_ONLY, main.getColorTextureView(), new GpuTextureView[0])) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT, pass.activeSubpass()));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("InSampler", scaled.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(3, 1, 0, 0);
            }
//#elseif MC >= 26.3
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "damoon render scale", main.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("InSampler", scaled.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(3, 1, 0, 0);
            }
//#elseif MC >= 26.2
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "damoon render scale", main.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderPipelines.TRACY_BLIT);
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("InSampler", scaled.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(3, 1, 0, 0);
            }
//#elseif MC >= 1.21.11
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "damoon render scale", main.getColorTextureView(), OptionalInt.empty())) {
                pass.setPipeline(RenderPipelines.TRACY_BLIT);
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("InSampler", scaled.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(0, 3);
            }
//#elseif MC >= 1.21.8
            scaled.blitAndBlendToTexture(main.getColorTextureView());
//#else
            scaled.blitAndBlendToTexture(main.getColorTexture());
//#endif
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static RenderTarget create(int w, int h) {
        RenderTarget t;
//#if MC >= 26.3
        // 원래 게임의 화면 버퍼(MainTarget)와 같은 형식
        t = new TextureTarget("damoon render scale", w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
//#elseif MC >= 26.2
        t = new TextureTarget("damoon render scale", w, h, true, GpuFormat.RGBA8_UNORM);
//#elseif MC >= 1.21.5
        t = new TextureTarget("damoon render scale", w, h, true);
//#elseif MC >= 1.21.3
        t = new TextureTarget(w, h, true);
//#elseif MC >= 1.17
        t = new TextureTarget(w, h, true, Minecraft.ON_OSX);
//#else
        t = new RenderTarget(w, h, true, Minecraft.ON_OSX);
//#endif
//#if MC >= 1.21.5 && MC < 1.21.11
        // 1.21.10 까지는 텍스처 자체 설정대로 읽으므로 부드럽게 늘어나게 선형으로
        if (t.getColorTexture() != null) t.getColorTexture().setTextureFilter(FilterMode.LINEAR, false);
//#endif
        return t;
    }

//#if MC < 1.21.5
    private static boolean fabulous(Minecraft mc) {
//#if MC >= 1.16
        return net.minecraft.client.Minecraft.useShaderTransparency();
//#else
        return false;
//#endif
    }
//#endif

    private static void free() {
        if (scaled != null) {
            try {
                scaled.destroyBuffers();
            } catch (Throwable ignored) {
                // 이미 지워졌으면 그만
            }
            scaled = null;
        }
    }

    private static void fail(Throwable t) {
        broken = true;
        active = false;
        Damoon.log("렌더 해상도 자동 조절을 끕니다", t);
        free();
    }
}
