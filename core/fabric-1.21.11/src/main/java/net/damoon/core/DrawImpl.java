package net.damoon.core;

import net.damoon.core.common.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/** 공통 화면 코드가 쓰는 그리기 도구 (1.21.11: GuiGraphics) */
public final class DrawImpl implements Draw {
    private static final Map<String, Identifier> IMAGES = new HashMap<>();
    private final GuiGraphics g;
    private final Font font;

    public DrawImpl(GuiGraphics g) {
        this.g = g;
        this.font = Minecraft.getInstance().font;
    }

    @Override public int width() { return g.guiWidth(); }

    @Override public int height() { return g.guiHeight(); }

    @Override
    public void rect(int x1, int y1, int x2, int y2, int argb) {
        if ((argb >>> 24) == 0 || x2 <= x1 || y2 <= y1) return;
        g.fill(x1, y1, x2, y2, argb);
    }

    @Override
    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) {
        if (((top | bottom) >>> 24) == 0) return;
        g.fillGradient(x1, y1, x2, y2, top, bottom);
    }

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        if ((argb >>> 24) < 8 || s == null || s.isEmpty()) return;
        g.drawString(font, s, x, y, argb, shadow);
    }

    @Override public int textWidth(String s) { return s == null ? 0 : font.width(s); }

    @Override public void push() { g.pose().pushMatrix(); }

    @Override public void translate(float x, float y) { g.pose().translate(x, y); }

    @Override public void scale(float s) { g.pose().scale(s, s); }

    @Override public void pop() { g.pose().popMatrix(); }

    @Override public void scissor(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }

    @Override public void endScissor() { g.disableScissor(); }

    @Override
    public void image(String name, int x, int y, int w, int h) {
        Identifier id = IMAGES.computeIfAbsent(name, n -> Identifier.fromNamespaceAndPath("damoon", "textures/gui/" + n + ".png"));
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, w, h);
    }

    @Override
    public void item(Object stack, int x, int y) {
        if (stack instanceof ItemStack s && !s.isEmpty()) g.renderItem(s, x, y);
    }
}
