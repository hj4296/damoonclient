package net.damoon.core;

import net.damoon.core.common.Perf;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * 빠른 그리기 엔진 - 글자 묶어 그리기 (1.8.9~1.12.2): 원래 게임은 글자 하나마다 따로 그리기 명령(glBegin/glEnd)을 내려서
 * HUD·채팅·이름표가 많으면 느림. 한 줄의 글자를 모아 두었다가 그림(텍스처)이 바뀔 때만 한 번에 그림.
 * 모양·위치·색은 원래 게임 계산을 그대로 씀.
 */
public final class FontBatch {
    private static final WorldRenderer BUF = new WorldRenderer(4096);
    private static final WorldVertexBufferUploader UPLOAD = new WorldVertexBufferUploader();
    private static boolean on, building;
    private static ResourceLocation tex;
    private static float r = 1f, g = 1f, b = 1f, a = 1f;
    private static Boolean conflict;

    private FontBatch() {}

    /** 한 줄 그리기 시작 (renderStringAtPos 처음) */
    public static void begin() {
        on = Perf.fastRender && !conflict();
        tex = null;
        building = false;
    }

    /** 한 줄 끝: 모아 둔 글자를 그림 */
    public static void end() {
        flush();
        on = false;
    }

    public static boolean on() {
        return on;
    }

    /** 이 그림(텍스처)으로 그려도 되는지: 다르면 모아 둔 것을 먼저 그리고 false (부른 쪽이 텍스처를 바꿈) */
    public static boolean sameTexture(ResourceLocation t) {
        if (t.equals(tex)) return true;
        flush();
        tex = t;
        return false;
    }

    /** 글자 색 (원래 게임이 바꾸는 색을 그대로 따라감) */
    public static void color(float red, float green, float blue, float alpha) {
        r = red;
        g = green;
        b = blue;
        a = alpha;
    }

    /** 글자 하나 = 네 꼭짓점 (원래 게임의 삼각형 띠 순서 0,1,2,3 → 사각형 순서 0,1,3,2) */
    public static void glyph(float x0, float y0, float u0, float v0,
                             float x1, float y1, float u1, float v1,
                             float x2, float y2, float u2, float v2,
                             float x3, float y3, float u3, float v3) {
        if (!building) {
            BUF.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            building = true;
        }
        BUF.pos(x0, y0, 0).tex(u0, v0).color(r, g, b, a).endVertex();
        BUF.pos(x1, y1, 0).tex(u1, v1).color(r, g, b, a).endVertex();
        BUF.pos(x3, y3, 0).tex(u3, v3).color(r, g, b, a).endVertex();
        BUF.pos(x2, y2, 0).tex(u2, v2).color(r, g, b, a).endVertex();
    }

    /** 모아 둔 글자를 한 번에 그림 (밑줄·취소선을 그리기 전, 텍스처를 바꾸기 전, 줄 끝) */
    public static void flush() {
        if (!building) return;
        building = false;
        BUF.finishDrawing();
        UPLOAD.draw(BUF);
        // 색 배열로 그린 뒤에는 현재 색이 정해지지 않으므로 원래 게임처럼 마지막 글자 색으로 맞춰 둠
        GL11.glColor4f(r, g, b, a);
    }

    /** 같은 일을 하는 다른 모드(옵티파인, 패처)가 있으면 그쪽에 맡김 */
    private static boolean conflict() {
        if (conflict == null) {
            conflict = has("Config") || has("net.optifine.Config") || has("optifine.OptiFineClassTransformer") || has("club.sk1er.patcher.Patcher")
                    || has("org.polyfrost.patcher.Patcher");
        }
        return conflict;
    }

    private static boolean has(String cls) {
        try {
            Class.forName(cls, false, FontBatch.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
