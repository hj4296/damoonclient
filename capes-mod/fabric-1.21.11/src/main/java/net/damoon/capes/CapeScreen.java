package net.damoon.capes;

import net.damoon.capes.core.Cape;
import net.damoon.capes.core.Capes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;

/** 망토 고르기 화면: 왼쪽은 미리보기, 오른쪽은 모든 공식 망토 */
public class CapeScreen extends Screen {
    private static final int CARD_W = 30, CARD_H = 44, GAP = 4, PANEL_W = 112;
    private static final int GOLD = 0xFFF3C969, WHITE = 0xFFFFFFFF, DIM = 0xFF8B93A7;

    private final Screen parent;
    private final long openedAt = System.currentTimeMillis();
    private double scroll;
    private int gridX, gridY, gridW, gridH, cols, top, bottom;
    private Button othersButton;

    public CapeScreen(Screen parent) {
        super(Component.literal("모든 망토"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        top = 36;
        bottom = this.height - 34;
        int left = 10;
        gridX = left + PANEL_W + 8;
        gridW = this.width - gridX - 10;
        cols = Math.max(1, (gridW + GAP) / (CARD_W + GAP));
        int used = cols * (CARD_W + GAP) - GAP;
        gridX += (gridW - used) / 2;
        gridW = used;
        gridY = top;
        gridH = bottom - top;
        scroll = Math.min(scroll, maxScroll());

        othersButton = Button.builder(othersLabel(), b -> {
            Capes.setShowOthers(!Capes.showOthers());
            b.setMessage(othersLabel());
        }).bounds(this.width / 2 - 154, this.height - 26, 200, 20).build();
        addRenderableWidget(othersButton);
        addRenderableWidget(Button.builder(Component.literal("완료"), b -> onClose())
                .bounds(this.width / 2 + 50, this.height - 26, 104, 20).build());

        // 그림 미리 받기 시작
        for (Cape c : Cape.all()) Capes.texture(c);
    }

    private static Component othersLabel() {
        return Component.literal("다른 사람 망토 보기: " + (Capes.showOthers() ? "§a켜짐" : "§7꺼짐"));
    }

    private int count() {
        return Cape.all().size() + 1; // 0번 = 없음
    }

    private int maxScroll() {
        int rows = (count() + cols - 1) / Math.max(1, cols);
        return Math.max(0, rows * (CARD_H + GAP) - GAP - gridH);
    }

    /** 화면 좌표 → 카드 번호 (없으면 -1) */
    private int cardAt(double mx, double my) {
        if (mx < gridX || mx >= gridX + gridW || my < gridY || my >= gridY + gridH) return -1;
        int col = (int) ((mx - gridX) / (CARD_W + GAP));
        int row = (int) ((my - gridY + scroll) / (CARD_H + GAP));
        if ((mx - gridX) - col * (CARD_W + GAP) >= CARD_W) return -1;
        if ((my - gridY + scroll) - row * (CARD_H + GAP) >= CARD_H) return -1;
        int i = row * cols + col;
        return col < cols && i < count() ? i : -1;
    }

    private static Cape capeAt(int i) {
        return i <= 0 ? null : Cape.all().get(i - 1);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.minecraft.level == null) g.fillGradient(0, 0, this.width, this.height, 0xFF0B0D14, 0xFF1A2030);
        else g.fill(0, 0, this.width, this.height, 0xA0080A10);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(this.font, "§l모든 망토 §r§7(" + Cape.all().size() + "개)", this.width / 2, 10, WHITE);
        String status = Capes.status();
        if (status.isEmpty()) status = "망토를 누르면 바로 입어요 · 이 모드/다문 클라이언트 사용자끼리 서로 보여요";
        g.drawCenteredString(this.font, status, this.width / 2, 22, DIM);

        renderPreview(g, mouseX, mouseY);
        renderGrid(g, mouseX, mouseY);
    }

    /* ---------- 왼쪽: 미리보기 ---------- */

    private void renderPreview(GuiGraphics g, int mouseX, int mouseY) {
        int x1 = 10, x2 = 10 + PANEL_W, y1 = top, y2 = bottom;
        g.fill(x1, y1, x2, y2, 0xD00A0D15);
        g.renderOutline(x1, y1, PANEL_W, y2 - y1, 0x40FFFFFF);

        Cape sel = Capes.selected();
        int nameY = y2 - 24;
        if (this.minecraft.player != null) {
            renderTurntable(g, x1 + 4, y1 + 4, x2 - 4, nameY - 4, this.minecraft.player);
        } else if (sel != null && Capes.texture(sel)) {
            // 월드 밖(메인 메뉴): 망토 앞면 크게
            int w = 50, h = 80, cx = (x1 + x2) / 2, cy = (y1 + nameY) / 2;
            g.blit(RenderPipelines.GUI_TEXTURED, AllCapes.textureId(sel.hash), cx - w / 2, cy - h / 2, 1f, 1f, w, h, 10, 16, 64, 32);
        } else {
            g.drawCenteredString(this.font, sel == null ? "원래 망토" : "불러오는 중…", (x1 + x2) / 2, (y1 + nameY) / 2 - 4, DIM);
        }
        g.drawCenteredString(this.font, sel == null ? "원래 망토" : sel.name, (x1 + x2) / 2, nameY, GOLD);
        g.drawCenteredString(this.font, sel == null ? "(바꾸지 않음)" : sel.english, (x1 + x2) / 2, nameY + 11, DIM);
    }

    /** 내 캐릭터를 천천히 돌려서 망토가 보이게 */
    private void renderTurntable(GuiGraphics g, int x1, int y1, int x2, int y2, LivingEntity entity) {
        EntityRenderer<? super LivingEntity, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(entity);
        EntityRenderState state = renderer.createRenderState(entity, 1.0F);
        state.lightCoords = 15728880;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof LivingEntityRenderState s) {
            float angle = ((System.currentTimeMillis() - openedAt) / 25f) % 360f; // 뒷모습부터 시작
            s.bodyRot = angle;
            s.yRot = 0;
            s.xRot = 0;
            if (s.pose == Pose.FALL_FLYING) s.pose = Pose.STANDING;
            s.boundingBoxWidth = s.boundingBoxWidth / s.scale;
            s.boundingBoxHeight = s.boundingBoxHeight / s.scale;
            s.scale = 1.0F;
        }
        int size = Math.max(20, Math.min((y2 - y1) * 2 / 5, (x2 - x1) * 2 / 3));
        Quaternionf rot = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf tilt = new Quaternionf().rotateX(-8f * (float) (Math.PI / 180.0));
        rot.mul(tilt);
        Vector3f offset = new Vector3f(0.0F, state.boundingBoxHeight / 2.0F + 0.0625F, 0.0F);
        g.submitEntityRenderState(state, size, offset, rot, tilt, x1, y1, x2, y2);
    }

    /* ---------- 오른쪽: 망토 목록 ---------- */

    private void renderGrid(GuiGraphics g, int mouseX, int mouseY) {
        Cape sel = Capes.selected();
        int hover = cardAt(mouseX, mouseY);
        g.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
        for (int i = 0; i < count(); i++) {
            int x = gridX + (i % cols) * (CARD_W + GAP);
            int y = gridY + (i / cols) * (CARD_H + GAP) - (int) scroll;
            if (y + CARD_H < gridY || y > gridY + gridH) continue;
            Cape c = capeAt(i);
            boolean selected = c == null ? sel == null : c == sel;
            g.fill(x, y, x + CARD_W, y + CARD_H, i == hover ? 0xC0303A50 : 0xA0101420);
            if (c == null) {
                g.drawCenteredString(this.font, "없음", x + CARD_W / 2, y + CARD_H / 2 - 4, DIM);
            } else if (Capes.texture(c)) {
                g.blit(RenderPipelines.GUI_TEXTURED, AllCapes.textureId(c.hash), x + 5, y + 4, 1f, 1f, 20, 32, 10, 16, 64, 32);
            } else {
                g.drawCenteredString(this.font, Capes.failed(c) ? "×" : "…", x + CARD_W / 2, y + CARD_H / 2 - 4, DIM);
            }
            if (selected) {
                g.renderOutline(x, y, CARD_W, CARD_H, GOLD);
                g.renderOutline(x + 1, y + 1, CARD_W - 2, CARD_H - 2, GOLD);
            }
        }
        g.disableScissor();

        // 스크롤 막대
        int max = maxScroll();
        if (max > 0) {
            int barH = Math.max(16, gridH * gridH / (gridH + max));
            int barY = gridY + (int) ((gridH - barH) * (scroll / max));
            int bx = Math.min(this.width - 4, gridX + gridW + 3);
            g.fill(bx, gridY, bx + 2, gridY + gridH, 0x30FFFFFF);
            g.fill(bx, barY, bx + 2, barY + barH, 0xC0FFFFFF);
        }

        if (hover >= 0) {
            Cape c = capeAt(hover);
            List<Component> lines = c == null
                    ? List.of(Component.literal("원래 망토"), Component.literal("§7계정에 있는 망토를 그대로 써요"))
                    : List.of(Component.literal(c.name), Component.literal("§7" + c.english));
            g.setTooltipForNextFrame(this.font, lines, Optional.empty(), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        int i = cardAt(event.x(), event.y());
        if (i < 0) return false;
        Capes.select(capeAt(i));
        AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - scrollY * (CARD_H + GAP) / 2.0));
        return true;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
