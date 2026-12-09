package net.damoon.core;

import net.damoon.core.common.Blur;
import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GLContext;

import java.nio.ByteBuffer;

/**
 * 모션 블러 (1.8.9): 월드(손 포함)를 다 그린 직후, HUD를 그리기 전에
 * "누적 화면 = 지금 화면 × (1 − a) + 누적 화면 × a" 를 만들고 그걸 화면에 다시 그려요.
 * 화면을 CPU로 읽거나 복사하지 않고 그리기 두 번으로 끝나서 가벼움. 셰이더 없이 고정 기능 GL 1.4만 사용.
 * GL 상태는 GlStateManager로 바꾸고 원래대로 되돌려서 게임의 상태 캐시가 어긋나지 않게 해요.
 */
public final class MotionBlur {
    private static final int CONSTANT_ALPHA = 0x8003, ONE_MINUS_CONSTANT_ALPHA = 0x8004;
    /** 누적 화면 (프레임버퍼를 쓸 수 있을 때) */
    private static Framebuffer acc;
    /** 프레임버퍼를 못 쓰는 오래된 그래픽 카드용: 화면을 복사해 둘 텍스처 */
    private static int copyTex = -1, copyW, copyH;
    private static boolean valid, broken;

    private MotionBlur() {}

    /** EntityRenderer.renderWorld 직후 (렌더 스레드) */
    public static void afterWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        if (broken || !Cfg.on("motionblur") || mc.theWorld == null) {
            release();
            return;
        }
        int w = mc.displayWidth, h = mc.displayHeight;
        if (w <= 0 || h <= 0) return;
        try {
            if (!GLContext.getCapabilities().OpenGL14) {
                broken = true;
                Damoon.log("모션 블러: 그래픽 카드가 OpenGL 1.4를 지원하지 않아 끕니다", null);
                return;
            }
            run(mc, w, h);
        } catch (Throwable t) {
            broken = true;
            Damoon.log("모션 블러를 끕니다", t);
            try {
                release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void run(Minecraft mc, int w, int h) {
        Framebuffer main = mc.getFramebuffer();
        boolean fbo = OpenGlHelper.isFramebufferEnabled() && main != null && main.framebufferTexture >= 0;

        // ---- 지금 상태 기억 ----
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        boolean light2d = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        boolean tex2d = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean fog = GL11.glIsEnabled(GL11.GL_FOG);
        boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, 1, 0, 1, -1, 1);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.disableAlpha();
        GlStateManager.disableFog();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.color(1f, 1f, 1f, 1f);
        try {
            if (fbo) withFramebuffer(main, w, h);
            else withCopy(w, h);
        } finally {
            // ---- 되돌리기 ----
            GL14.glBlendColor(0f, 0f, 0f, 0f);
            GlStateManager.tryBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
            if (blend) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            if (cull) GlStateManager.enableCull();
            if (lighting) GlStateManager.enableLighting();
            if (fog) GlStateManager.enableFog();
            if (alpha) GlStateManager.enableAlpha();
            GlStateManager.depthMask(depthMask);
            if (depth) GlStateManager.enableDepth();
            GlStateManager.matrixMode(GL11.GL_TEXTURE);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.bindTexture(bound);
            if (!tex2d) GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            if (light2d) GlStateManager.enableTexture2D();
            else GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(unit);
        }
    }

    /** 보통: 누적 화면에 지금 화면을 섞고, 그 결과를 화면에 그림 */
    private static void withFramebuffer(Framebuffer main, int w, int h) {
        try {
            if (acc == null) {
                acc = new Framebuffer(w, h, false);
                restart();
            } else if (acc.framebufferWidth != w || acc.framebufferHeight != h) {
                acc.createBindFramebuffer(w, h);
                restart();
            }
            float a = Blur.frame();
            boolean mix = valid && a > 0.01f;

            // 1) 누적 = 지금 × (1 − a) + 누적 × a   (처음엔 그대로 복사)
            acc.bindFramebuffer(true);
            if (mix) {
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(ONE_MINUS_CONSTANT_ALPHA, CONSTANT_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                GL14.glBlendColor(0f, 0f, 0f, a);
            } else {
                GlStateManager.disableBlend();
            }
            GlStateManager.bindTexture(main.framebufferTexture);
            quad();

            // 2) 화면 = 누적 (화면의 알파는 그대로)
            main.bindFramebuffer(true);
            if (mix) {
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ONE);
                GlStateManager.bindTexture(acc.framebufferTexture);
                quad();
            }
            valid = true;
        } finally {
            main.bindFramebuffer(true);
        }
    }

    /** 프레임버퍼가 꺼진 경우: 지난 화면 텍스처를 덮고, 지금 화면을 텍스처로 복사 */
    private static void withCopy(int w, int h) {
        if (copyTex < 0 || copyW != w || copyH != h) {
            if (copyTex < 0) copyTex = GL11.glGenTextures();
            GlStateManager.bindTexture(copyTex);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            copyW = w;
            copyH = h;
            restart();
        }
        float a = Blur.frame();
        GlStateManager.bindTexture(copyTex);
        if (valid && a > 0.01f) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(CONSTANT_ALPHA, ONE_MINUS_CONSTANT_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
            GL14.glBlendColor(0f, 0f, 0f, a);
            quad();
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
        valid = true;
    }

    private static final int GL_TEXTURE_MAX_LEVEL = 0x813D;

    /** 화면 전체를 덮는 사각형 (텍스처 좌표는 GL 기준: 아래가 0) */
    private static void quad() {
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(0, 0, 0).tex(0, 0).endVertex();
        wr.pos(1, 0, 0).tex(1, 0).endVertex();
        wr.pos(1, 1, 0).tex(1, 1).endVertex();
        wr.pos(0, 1, 0).tex(0, 1).endVertex();
        t.draw();
    }

    private static void restart() {
        valid = false;
        Blur.reset();
    }

    /** 꺼졌을 때: 만든 것들을 지우고 처음 상태로 */
    private static void release() {
        if (acc != null) {
            acc.deleteFramebuffer();
            acc = null;
        }
        if (copyTex >= 0) {
            GlStateManager.deleteTexture(copyTex);
            copyTex = -1;
        }
        valid = false;
        Blur.reset();
    }
}
