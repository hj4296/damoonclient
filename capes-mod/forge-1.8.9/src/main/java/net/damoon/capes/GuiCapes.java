package net.damoon.capes;

import net.damoon.capes.core.Cape;
import net.damoon.capes.core.Capes;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** 망토 고르기 화면 (1.8.9): 왼쪽은 미리보기, 오른쪽은 모든 공식 망토 */
public class GuiCapes extends GuiScreen {
    private static final int CARD_W = 30, CARD_H = 44, GAP = 4, PANEL_W = 112;
    private static final int GOLD = 0xF3C969, DIM = 0x8B93A7;
    private static final int OTHERS = 0, DONE = 1;

    private final GuiScreen parent;
    private final long openedAt = System.currentTimeMillis();
    private int scrollRow;
    private int gridX, gridY, gridW, gridH, cols, rowsVisible, top, bottom;

    public GuiCapes(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        top = 36;
        bottom = this.height - 34;
        gridX = 10 + PANEL_W + 8;
        gridW = this.width - gridX - 10;
        cols = Math.max(1, (gridW + GAP) / (CARD_W + GAP));
        int used = cols * (CARD_W + GAP) - GAP;
        gridX += (gridW - used) / 2;
        gridW = used;
        gridY = top;
        gridH = bottom - top;
        rowsVisible = Math.max(1, (gridH + GAP) / (CARD_H + GAP));
        scrollRow = Math.min(scrollRow, maxScrollRow());

        this.buttonList.clear();
        this.buttonList.add(new GuiButton(OTHERS, this.width / 2 - 154, this.height - 26, 200, 20, othersLabel()));
        this.buttonList.add(new GuiButton(DONE, this.width / 2 + 50, this.height - 26, 104, 20, "완료"));
        for (Cape c : Cape.all()) Capes.texture(c);
    }

    private static String othersLabel() {
        return "다른 사람 망토 보기: " + (Capes.showOthers() ? "§a켜짐" : "§7꺼짐");
    }

    private int count() {
        return Cape.all().size() + 1; // 0번 = 없음
    }

    private int maxScrollRow() {
        int rows = (count() + cols - 1) / Math.max(1, cols);
        return Math.max(0, rows - rowsVisible);
    }

    private int cardAt(int mx, int my) {
        if (mx < gridX || mx >= gridX + gridW || my < gridY || my >= gridY + rowsVisible * (CARD_H + GAP)) return -1;
        int col = (mx - gridX) / (CARD_W + GAP);
        int row = (my - gridY) / (CARD_H + GAP);
        if ((mx - gridX) - col * (CARD_W + GAP) >= CARD_W || (my - gridY) - row * (CARD_H + GAP) >= CARD_H) return -1;
        int i = (row + scrollRow) * cols + col;
        return col < cols && i < count() ? i : -1;
    }

    private static Cape capeAt(int i) {
        return i <= 0 ? null : Cape.all().get(i - 1);
    }

    @Override
    protected void actionPerformed(GuiButton b) throws IOException {
        if (b.id == OTHERS) {
            Capes.setShowOthers(!Capes.showOthers());
            b.displayString = othersLabel();
        } else if (b.id == DONE) {
            this.mc.displayGuiScreen(parent);
        }
    }

    @Override
    protected void keyTyped(char c, int key) throws IOException {
        if (key == 1) this.mc.displayGuiScreen(parent);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        super.mouseClicked(mx, my, button);
        if (button != 0) return;
        int i = cardAt(mx, my);
        if (i < 0) return;
        Capes.select(capeAt(i));
        this.mc.getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Mouse.getEventDWheel();
        if (d != 0) scrollRow = Math.max(0, Math.min(maxScrollRow(), scrollRow + (d > 0 ? -1 : 1)));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (this.mc.theWorld == null) this.drawGradientRect(0, 0, this.width, this.height, 0xFF0B0D14, 0xFF1A2030);
        else drawRect(0, 0, this.width, this.height, 0xA0080A10);

        this.drawCenteredString(this.fontRendererObj, "§l모든 망토 §r§7(" + Cape.all().size() + "개)", this.width / 2, 10, 0xFFFFFF);
        String status = Capes.status();
        if (status.isEmpty()) status = "망토를 누르면 바로 입어요 · 이 모드/다문 클라이언트 사용자끼리 서로 보여요";
        this.drawCenteredString(this.fontRendererObj, status, this.width / 2, 22, DIM);

        drawPreview();
        int hover = drawGrid(mouseX, mouseY);
        super.drawScreen(mouseX, mouseY, partialTicks);

        if (hover >= 0) {
            Cape c = capeAt(hover);
            List<String> lines = c == null
                    ? Arrays.asList("원래 망토", "§7계정에 있는 망토를 그대로 써요")
                    : Arrays.asList(c.name, "§7" + c.english);
            this.drawHoveringText(lines, mouseX, mouseY);
            GlStateManager.disableLighting();
        }
    }

    private static void outline(int x, int y, int w, int h, int c) {
        drawRect(x, y, x + w, y + 1, c);
        drawRect(x, y + h - 1, x + w, y + h, c);
        drawRect(x, y, x + 1, y + h, c);
        drawRect(x + w - 1, y, x + w, y + h, c);
    }

    private void drawCapeFront(Cape c, int x, int y, int w, int h) {
        this.mc.getTextureManager().bindTexture(AllCapes.textureId(c.hash));
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        Gui.drawScaledCustomSizeModalRect(x, y, 1, 1, 10, 16, w, h, 64, 32);
    }

    /* ---------- 왼쪽: 미리보기 ---------- */

    private void drawPreview() {
        int x1 = 10, x2 = 10 + PANEL_W, y1 = top, y2 = bottom;
        drawRect(x1, y1, x2, y2, 0xD00A0D15);
        outline(x1, y1, PANEL_W, y2 - y1, 0x40FFFFFF);
        Cape sel = Capes.selected();
        int nameY = y2 - 24, cx = (x1 + x2) / 2;
        if (this.mc.thePlayer != null) {
            int size = Math.max(20, Math.min((nameY - y1) * 2 / 5, PANEL_W * 2 / 3));
            drawTurntable(cx, nameY - 14, size / 2, this.mc.thePlayer);
        } else if (sel != null && Capes.texture(sel)) {
            drawCapeFront(sel, cx - 25, (y1 + nameY) / 2 - 40, 50, 80);
        } else {
            this.drawCenteredString(this.fontRendererObj, sel == null ? "원래 망토" : "불러오는 중…", cx, (y1 + nameY) / 2 - 4, DIM);
        }
        this.drawCenteredString(this.fontRendererObj, sel == null ? "원래 망토" : sel.name, cx, nameY, GOLD);
        this.drawCenteredString(this.fontRendererObj, sel == null ? "(바꾸지 않음)" : sel.english, cx, nameY + 11, DIM);
    }

    /** 내 캐릭터를 천천히 돌려서 망토가 보이게 (GuiInventory.drawEntityOnScreen 과 같은 방식) */
    private void drawTurntable(int x, int y, int scale, EntityLivingBase e) {
        float angle = (180f + (System.currentTimeMillis() - openedAt) / 25f) % 360f; // 뒷모습부터
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, 50.0F);
        GlStateManager.scale((float) (-scale), (float) scale, (float) scale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        float body = e.renderYawOffset, prevBody = e.prevRenderYawOffset, yaw = e.rotationYaw, pitch = e.rotationPitch;
        float head = e.rotationYawHead, prevHead = e.prevRotationYawHead;
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(-8.0F, 1.0F, 0.0F, 0.0F);
        e.renderYawOffset = e.prevRenderYawOffset = angle;
        e.rotationYaw = angle;
        e.rotationPitch = 0;
        e.rotationYawHead = e.prevRotationYawHead = angle;
        RenderManager rm = this.mc.getRenderManager();
        rm.setPlayerViewY(180.0F);
        rm.setRenderShadow(false);
        rm.renderEntityWithPosYaw(e, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        rm.setRenderShadow(true);
        e.renderYawOffset = body;
        e.prevRenderYawOffset = prevBody;
        e.rotationYaw = yaw;
        e.rotationPitch = pitch;
        e.rotationYawHead = head;
        e.prevRotationYawHead = prevHead;
        GlStateManager.popMatrix();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /* ---------- 오른쪽: 망토 목록 ---------- */

    private int drawGrid(int mouseX, int mouseY) {
        Cape sel = Capes.selected();
        int hover = cardAt(mouseX, mouseY);
        for (int r = 0; r < rowsVisible; r++) {
            for (int col = 0; col < cols; col++) {
                int i = (r + scrollRow) * cols + col;
                if (i >= count()) break;
                int x = gridX + col * (CARD_W + GAP), y = gridY + r * (CARD_H + GAP);
                Cape c = capeAt(i);
                boolean selected = c == null ? sel == null : c == sel;
                drawRect(x, y, x + CARD_W, y + CARD_H, i == hover ? 0xC0303A50 : 0xA0101420);
                if (c == null) {
                    this.drawCenteredString(this.fontRendererObj, "없음", x + CARD_W / 2, y + CARD_H / 2 - 4, DIM);
                } else if (Capes.texture(c)) {
                    drawCapeFront(c, x + 5, y + 4, 20, 32);
                } else {
                    this.drawCenteredString(this.fontRendererObj, Capes.failed(c) ? "×" : "…", x + CARD_W / 2, y + CARD_H / 2 - 4, DIM);
                }
                if (selected) {
                    outline(x, y, CARD_W, CARD_H, 0xFF000000 | GOLD);
                    outline(x + 1, y + 1, CARD_W - 2, CARD_H - 2, 0xFF000000 | GOLD);
                }
            }
        }
        int max = maxScrollRow();
        if (max > 0) {
            int h = rowsVisible * (CARD_H + GAP) - GAP;
            int barH = Math.max(16, h * rowsVisible / (rowsVisible + max));
            int barY = gridY + (h - barH) * scrollRow / max;
            int bx = Math.min(this.width - 4, gridX + gridW + 3);
            drawRect(bx, gridY, bx + 2, gridY + h, 0x30FFFFFF);
            drawRect(bx, barY, bx + 2, barY + barH, 0xC0FFFFFF);
        }
        return hover;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
