package net.damoon.core;

import net.damoon.core.common.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
//#if MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiComponent;
//#endif
//#if MC >= 1.16 && MC < 1.20
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 1.21.6
import net.minecraft.client.renderer.RenderPipelines;
//#elseif MC >= 1.21.2
import net.minecraft.client.renderer.RenderType;
//#elseif MC >= 1.20
import com.mojang.blaze3d.systems.RenderSystem;
//#endif
//#if MC < 1.21.6
import java.util.ArrayDeque;
//#endif

/**
 * 공통 화면 코드(HUD·메뉴)가 쓰는 그리기 도구. 버전마다 그리는 방법이 달라서 여기서만 갈라짐:
 * 1.20 부터 GuiGraphics, 1.16~1.19 는 PoseStack, 1.14~1.15 는 옛 GL 행렬.
 */
public final class DrawImpl implements Draw {
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
//#if MC >= 1.20
    private final GuiGraphics g;
//#elseif MC >= 1.16
    private final PoseStack pose;
//#endif
//#if MC < 1.21.6
    /** 잘라내기·아이템 위치 계산용: 지금까지의 이동·배율 {x, y, 배율} */
    private float tx, ty, ts = 1f;
    private final ArrayDeque<float[]> stack = new ArrayDeque<>();
//#endif

//#if MC >= 1.20
    public DrawImpl(GuiGraphics g) { this.g = g; }
//#elseif MC >= 1.16
    public DrawImpl(PoseStack pose) { this.pose = pose; }
//#else
    public DrawImpl() {}
//#endif

    @Override public int width() { return mc.getWindow().getGuiScaledWidth(); }

    @Override public int height() { return mc.getWindow().getGuiScaledHeight(); }

    @Override
    public void rect(int x1, int y1, int x2, int y2, int argb) {
        if ((argb >>> 24) == 0 || x2 <= x1 || y2 <= y1) return;
//#if MC >= 1.20
        g.fill(x1, y1, x2, y2, argb);
//#elseif MC >= 1.16
        GuiComponent.fill(pose, x1, y1, x2, y2, argb);
//#else
        GuiComponent.fill(x1, y1, x2, y2, argb);
//#endif
    }

    @Override
    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) {
        if (((top | bottom) >>> 24) == 0 || x2 <= x1 || y2 <= y1) return;
//#if MC >= 1.20
        g.fillGradient(x1, y1, x2, y2, top, bottom);
//#else
        // 옛 버전은 그라데이션 함수가 화면 객체 안에 숨어 있어서 한 줄씩 섞은 색으로 채움
        int h = y2 - y1;
        for (int i = 0; i < h; i++) rect(x1, y1 + i, x2, y1 + i + 1, mix(top, bottom, h == 1 ? 0f : i / (float) (h - 1)));
//#endif
    }

//#if MC < 1.20
    private static int mix(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s < 32; s += 8) {
            int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
            r |= Math.round(ca + (cb - ca) * t) << s;
        }
        return r;
    }
//#endif

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        if ((argb >>> 24) < 8 || s == null || s.isEmpty()) return;
//#if MC >= 1.20
        g.drawString(font, s, x, y, argb, shadow);
//#elseif MC >= 1.16
        if (shadow) font.drawShadow(pose, s, x, y, argb);
        else font.draw(pose, s, x, y, argb);
//#else
        if (shadow) font.drawShadow(s, x, y, argb);
        else font.draw(s, x, y, argb);
//#endif
    }

    @Override public int textWidth(String s) { return s == null ? 0 : font.width(s); }

    @Override
    public void push() {
//#if MC >= 1.21.6
        g.pose().pushMatrix();
//#else
//#if MC >= 1.20
        g.pose().pushPose();
//#elseif MC >= 1.16
        pose.pushPose();
//#else
        RenderSystem.pushMatrix();
//#endif
        stack.push(new float[]{tx, ty, ts});
//#endif
    }

    @Override
    public void translate(float x, float y) {
//#if MC >= 1.21.6
        g.pose().translate(x, y);
//#else
//#if MC >= 1.20
        g.pose().translate(x, y, 0);
//#elseif MC >= 1.16
        pose.translate(x, y, 0);
//#else
        RenderSystem.translatef(x, y, 0);
//#endif
        tx += x * ts;
        ty += y * ts;
//#endif
    }

    @Override
    public void scale(float s) {
//#if MC >= 1.21.6
        g.pose().scale(s, s);
//#else
//#if MC >= 1.20
        g.pose().scale(s, s, 1);
//#elseif MC >= 1.16
        pose.scale(s, s, 1);
//#else
        RenderSystem.scalef(s, s, 1);
//#endif
        ts *= s;
//#endif
    }

    @Override
    public void pop() {
//#if MC >= 1.21.6
        g.pose().popMatrix();
//#else
//#if MC >= 1.20
        g.pose().popPose();
//#elseif MC >= 1.16
        pose.popPose();
//#else
        RenderSystem.popMatrix();
//#endif
        float[] t = stack.poll();
        if (t != null) {
            tx = t[0];
            ty = t[1];
            ts = t[2];
        }
//#endif
    }

    @Override
    public void scissor(int x1, int y1, int x2, int y2) {
//#if MC >= 1.21.6
        g.enableScissor(x1, y1, x2, y2);
//#elseif MC >= 1.20
        g.enableScissor(Math.round(tx + x1 * ts), Math.round(ty + y1 * ts), Math.round(tx + x2 * ts), Math.round(ty + y2 * ts));
//#else
        // 화면 좌표 → 창 픽셀 좌표 (GL 은 아래에서 위로 셈)
        double k = mc.getWindow().getGuiScale();
        int wx1 = (int) Math.round((tx + x1 * ts) * k), wy2 = (int) Math.round((ty + y2 * ts) * k);
        int wx2 = (int) Math.round((tx + x2 * ts) * k), wy1 = (int) Math.round((ty + y1 * ts) * k);
//#if MC >= 1.16
        RenderSystem.enableScissor(wx1, mc.getWindow().getHeight() - wy2, Math.max(0, wx2 - wx1), Math.max(0, wy2 - wy1));
//#else
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL11.glScissor(wx1, mc.getWindow().getHeight() - wy2, Math.max(0, wx2 - wx1), Math.max(0, wy2 - wy1));
//#endif
//#endif
    }

    @Override
    public void endScissor() {
//#if MC >= 1.20
        g.disableScissor();
//#elseif MC >= 1.16
        RenderSystem.disableScissor();
//#else
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
//#endif
    }

    @Override
    public void image(String name, int x, int y, int w, int h) {
        Identifier id = Assets.image(name);
//#if MC >= 1.21.6
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, w, h);
//#elseif MC >= 1.21.2
        g.blit(RenderType::guiTextured, id, x, y, 0f, 0f, w, h, w, h);
//#elseif MC >= 1.20
        RenderSystem.enableBlend();
        g.blit(id, x, y, 0f, 0f, w, h, w, h);
        RenderSystem.disableBlend();
//#else
        RenderSystem.enableBlend();
//#if MC >= 1.17
        RenderSystem.setShaderTexture(0, id);
//#else
        mc.getTextureManager().bind(id);
//#endif
//#if MC >= 1.16
        GuiComponent.blit(pose, x, y, 0f, 0f, w, h, w, h);
//#else
        GuiComponent.blit(x, y, 0f, 0f, w, h, w, h);
//#endif
        RenderSystem.disableBlend();
//#endif
    }

    @Override
    public void item(Object stack, int x, int y) {
        if (!(stack instanceof ItemStack) || ((ItemStack) stack).isEmpty()) return;
        ItemStack s = (ItemStack) stack;
//#if MC >= 1.20
        g.renderItem(s, x, y);
//#elseif MC >= 1.19.4
        mc.getItemRenderer().renderAndDecorateItem(pose, s, x, y);
//#else
        // 옛 버전 아이템 그리기는 위의 이동·배율을 모르므로 화면 좌표로 바꿔서 그림
        mc.getItemRenderer().renderAndDecorateItem(s, Math.round(tx + x * ts), Math.round(ty + y * ts));
//#endif
    }
}
