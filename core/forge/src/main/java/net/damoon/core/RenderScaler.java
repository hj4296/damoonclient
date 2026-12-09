package net.damoon.core;

import net.damoon.core.common.Damoon;
import net.damoon.core.common.RenderScale;
import net.damoon.core.mixin.MinecraftFramebufferAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.EXTFramebufferBlit;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * 렌더 해상도 자동 조절 (포지): 월드를 그리는 동안만 게임의 화면 버퍼와 화면 크기를 작은 것으로 바꿔 두고,
 * 다 그리면 되돌린 뒤 원래 화면 버퍼에 부드럽게 늘려 붙임. HUD·채팅·메뉴는 원래 해상도로 그려져서 또렷함.
 * 배율은 공통 코드(RenderScale)가 FPS를 보고 정함.
 */
public final class RenderScaler {
    private static Framebuffer scaled, main;
    private static int fullW, fullH;
    private static boolean active, broken;

    private RenderScaler() {}

    /** EntityRenderer.renderWorld 바로 앞 */
    public static void begin() {
        if (active || broken) return;
        float s = RenderScale.frame();
        if (s >= 0.999f) {
            free();
            return;
        }
        try {
            Minecraft mc = Minecraft.getMinecraft();
            Framebuffer m = mc.getFramebuffer();
            if (m == null || !OpenGlHelper.isFramebufferEnabled() || m.framebufferObject < 0) return;
            int w = mc.displayWidth, h = mc.displayHeight;
            if (w <= 8 || h <= 8) return;
            int tw = RenderScale.size(w, s), th = RenderScale.size(h, s);
            if (tw >= w && th >= h) return;
            if (scaled == null || scaled.framebufferWidth != tw || scaled.framebufferHeight != th) {
                free();
                scaled = new Framebuffer(tw, th, true);
                scaled.setFramebufferFilter(GL11.GL_LINEAR);
            }
            main = m;
            fullW = w;
            fullH = h;
            ((MinecraftFramebufferAccessor) mc).damoon$setFramebuffer(scaled);
            mc.displayWidth = tw;
            mc.displayHeight = th;
            active = true;
            scaled.bindFramebuffer(true);
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** renderWorld 바로 뒤: 원래대로 되돌리고 늘려 붙임 */
    public static void end() {
        if (!active) return;
        active = false;
        Minecraft mc = Minecraft.getMinecraft();
        ((MinecraftFramebufferAccessor) mc).damoon$setFramebuffer(main);
        mc.displayWidth = fullW;
        mc.displayHeight = fullH;
        try {
            main.bindFramebuffer(true);
            ContextCapabilities caps = GLContext.getCapabilities();
            if (caps.OpenGL30 || caps.GL_EXT_framebuffer_blit) {
                int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
                if (caps.OpenGL30) {
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scaled.framebufferObject);
                    GL30.glBlitFramebuffer(0, 0, scaled.framebufferWidth, scaled.framebufferHeight, 0, 0, fullW, fullH,
                            GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                } else {
                    EXTFramebufferBlit.glBlitFramebufferEXT(0, 0, scaled.framebufferWidth, scaled.framebufferHeight, 0, 0, fullW, fullH,
                            GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
                }
                main.bindFramebuffer(true);
            } else {
                // 아주 오래된 그래픽 카드: 작은 화면을 그림처럼 늘려 그림
                scaled.framebufferRenderExt(fullW, fullH, true);
                main.bindFramebuffer(true);
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void free() {
        if (scaled != null) {
            try {
                scaled.deleteFramebuffer();
            } catch (Throwable ignored) {
                // 이미 지워졌으면 그만
            }
            scaled = null;
        }
    }

    private static void fail(Throwable t) {
        broken = true;
        if (active) end();
        Damoon.log("렌더 해상도 자동 조절을 끕니다", t);
        free();
    }
}
