package net.damoon.core.screen;

import net.damoon.core.DamoonCore;
import net.damoon.core.DrawImpl;
import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** 공통 화면(Ui)을 마인크래프트 화면으로 감쌈 */
public final class DamoonScreen extends Screen {
    public final Ui ui;

    public DamoonScreen(Ui ui) {
        super(Component.literal("Damoon Client"));
        this.ui = ui;
        ui.self = this;
    }

    @Override
    protected void init() {
        ui.resize(this.width, this.height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ui.render(new DrawImpl(g), mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 배경은 공통 화면이 직접 그림
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return ui.mouseClicked(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        return ui.mouseReleased(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return ui.mouseDragged(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        return ui.mouseScrolled(x, y, v);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) return ui.escape();
        if (e.key() == GLFW.GLFW_KEY_BACKSPACE) return ui.backspace();
        if (ui instanceof MenuUi && DamoonCore.menuKey.matches(e)) {
            ui.close();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        int cp = e.codepoint();
        return cp <= 0xFFFF && ui.charTyped((char) cp);
    }

    @Override
    public boolean isPauseScreen() {
        return ui.pausesGame();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
