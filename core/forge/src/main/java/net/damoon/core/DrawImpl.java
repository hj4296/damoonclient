package net.damoon.core;

import net.damoon.core.common.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** 공통 화면 코드가 쓰는 그리기 도구 (1.8.9: GlStateManager + Tessellator) */
public final class DrawImpl implements Draw {
    private static final Map<String, ResourceLocation> IMAGES = new HashMap<String, ResourceLocation>();
    private final Minecraft mc = Minecraft.getMinecraft();
    private final FontRenderer font = mc.fontRendererObj;
    private final int w, h, factor;
    private float tx, ty, ts = 1f;
    private final ArrayDeque<float[]> stack = new ArrayDeque<float[]>();

    /** HUD: 이어지는 사각형을 한 번에 모아 그림 (다른 걸 그리기 전·끝날 때 flush) */
    private final boolean batch;
    private boolean open;

    public DrawImpl() {
        this(false);
    }

    public DrawImpl(boolean batch) {
        this.batch = batch;
        ScaledResolution sr = new ScaledResolution(mc);
        w = sr.getScaledWidth();
        h = sr.getScaledHeight();
        factor = sr.getScaleFactor();
    }

    @Override public int width() { return w; }

    @Override public int height() { return h; }

    @Override
    public void rect(int x1, int y1, int x2, int y2, int argb) {
        if ((argb >>> 24) == 0 || x2 <= x1 || y2 <= y1) return;
        quad(x1, y1, x2, y2, argb, argb);
    }

    @Override
    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) {
        if (((top | bottom) >>> 24) == 0 || x2 <= x1 || y2 <= y1) return;
        quad(x1, y1, x2, y2, top, bottom);
    }

    /** 알파 테스트를 끄고 그림 (흐린 색도 보이게) */
    private void quad(int x1, int y1, int x2, int y2, int top, int bottom) {
        if (batch) {
            WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
            if (!open) {
                quadState();
                wr.begin(7, DefaultVertexFormats.POSITION_COLOR);
                open = true;
            }
            vertices(wr, x1, y1, x2, y2, top, bottom);
            return;
        }
        quadState();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_COLOR);
        vertices(wr, x1, y1, x2, y2, top, bottom);
        t.draw();
        quadDone();
    }

    /** 모아 둔 사각형을 그림 */
    public void flush() {
        if (!open) return;
        open = false;
        Tessellator.getInstance().draw();
        quadDone();
    }

    private static void quadState() {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
    }

    private static void vertices(WorldRenderer wr, int x1, int y1, int x2, int y2, int top, int bottom) {
        wr.pos(x2, y1, 0).color(r(top), g(top), b(top), a(top)).endVertex();
        wr.pos(x1, y1, 0).color(r(top), g(top), b(top), a(top)).endVertex();
        wr.pos(x1, y2, 0).color(r(bottom), g(bottom), b(bottom), a(bottom)).endVertex();
        wr.pos(x2, y2, 0).color(r(bottom), g(bottom), b(bottom), a(bottom)).endVertex();
    }

    private static void quadDone() {
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
    }

    private static int a(int c) { return c >>> 24; }

    private static int r(int c) { return (c >> 16) & 255; }

    private static int g(int c) { return (c >> 8) & 255; }

    private static int b(int c) { return c & 255; }

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        flush();
        if ((argb >>> 24) < 8 || s == null || s.isEmpty()) return;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        font.drawString(glyphs(s), x, y, argb, shadow);
    }

    @Override public int textWidth(String s) { return s == null ? 0 : font.getStringWidth(glyphs(s)); }

    /** 1.8.9 기본 글꼴의 가운뎃점(·)은 가로 2칸·세로 1칸이라 "-"처럼 보임 → 둥근 점(∙)으로 */
    private static String glyphs(String s) {
        return s.indexOf('\u00b7') < 0 ? s : s.replace('\u00b7', '\u2219');
    }

    @Override
    public void push() {
        flush();
        GlStateManager.pushMatrix();
        stack.push(new float[]{tx, ty, ts});
    }

    @Override
    public void translate(float x, float y) {
        flush();
        GlStateManager.translate(x, y, 0);
        tx += x * ts;
        ty += y * ts;
    }

    @Override
    public void scale(float s) {
        flush();
        GlStateManager.scale(s, s, 1);
        ts *= s;
    }

    @Override
    public void pop() {
        flush();
        GlStateManager.popMatrix();
        float[] t = stack.poll();
        if (t != null) {
            tx = t[0];
            ty = t[1];
            ts = t[2];
        }
    }

    @Override
    public void scissor(int x1, int y1, int x2, int y2) {
        flush();
        float sx1 = tx + x1 * ts, sy1 = ty + y1 * ts, sx2 = tx + x2 * ts, sy2 = ty + y2 * ts;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(Math.round(sx1 * factor), Math.round(mc.displayHeight - sy2 * factor),
                Math.max(0, Math.round((sx2 - sx1) * factor)), Math.max(0, Math.round((sy2 - sy1) * factor)));
    }

    @Override
    public void endScissor() {
        flush();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    @Override
    public void image(String name, int x, int y, int w, int h) {
        flush();
        ResourceLocation id = IMAGES.get(name);
        if (id == null) IMAGES.put(name, id = new ResourceLocation("damoon", "textures/gui/" + name + ".png"));
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1f, 1f, 1f, 1f);
        mc.getTextureManager().bindTexture(id);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, w, h);
    }

    @Override
    public void item(Object stack, int x, int y) {
        flush();
        if (!(stack instanceof ItemStack)) return;
        GlStateManager.pushMatrix();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableDepth();
        mc.getRenderItem().renderItemAndEffectIntoGUI((ItemStack) stack, x, y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableDepth();
        GlStateManager.popMatrix();
    }
}
