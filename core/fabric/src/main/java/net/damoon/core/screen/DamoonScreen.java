package net.damoon.core.screen;

import net.damoon.core.DamoonCore;
import net.damoon.core.DrawImpl;
import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.Ui;
//#if MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#elseif MC >= 1.16
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
import net.minecraft.client.gui.screens.Screen;
//#if MC >= 1.21.9
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif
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
//#if MC >= 26.4
    public void render(GuiGraphics g) {
        ui.render(new DrawImpl(g), g.mouseX(), g.mouseY(), g.partialTicks());
//#elseif MC >= 1.20
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ui.render(new DrawImpl(g), mouseX, mouseY, partialTick);
//#elseif MC >= 1.16
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        ui.render(new DrawImpl(pose), mouseX, mouseY, partialTick);
//#else
    public void render(int mouseX, int mouseY, float partialTick) {
        ui.render(new DrawImpl(), mouseX, mouseY, partialTick);
//#endif
    }
//#if MC >= 1.20.2

    @Override
//#if MC >= 26.4
    public void renderBackground(GuiGraphics g) {
//#else
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
//#endif
        // 배경은 공통 화면이 직접 그림
    }
//#endif

    @Override
//#if MC < 1.21.9
    public boolean mouseClicked(double x, double y, int button) {
        return ui.mouseClicked(x, y, button);
//#else
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return ui.mouseClicked(e.x(), e.y(), e.button());
//#endif
    }

    @Override
//#if MC < 1.21.9
    public boolean mouseReleased(double x, double y, int button) {
        return ui.mouseReleased(x, y, button);
//#else
    public boolean mouseReleased(MouseButtonEvent e) {
        return ui.mouseReleased(e.x(), e.y(), e.button());
//#endif
    }

    @Override
//#if MC < 1.21.9
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return ui.mouseDragged(x, y, button);
//#else
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return ui.mouseDragged(e.x(), e.y(), e.button());
//#endif
    }

    @Override
//#if MC >= 1.20.2
    public boolean mouseScrolled(double x, double y, double h, double v) {
//#else
    public boolean mouseScrolled(double x, double y, double v) {
//#endif
        return ui.mouseScrolled(x, y, v);
    }

    @Override
//#if MC < 1.21.9
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) return ui.escape();
        if (key == GLFW.GLFW_KEY_BACKSPACE) return ui.backspace();
        if (ui instanceof MenuUi && DamoonCore.menuKey.matches(key, scan)) {
//#else
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) return ui.escape();
        if (e.key() == GLFW.GLFW_KEY_BACKSPACE) return ui.backspace();
        if (ui instanceof MenuUi && DamoonCore.menuKey.matches(e)) {
//#endif
            ui.close();
            return true;
        }
        return false;
    }

    @Override
//#if MC < 1.21.9
    public boolean charTyped(char c, int mods) {
        return ui.charTyped(c);
//#else
    public boolean charTyped(CharacterEvent e) {
        int cp = e.codepoint();
        return cp <= 0xFFFF && ui.charTyped((char) cp);
//#endif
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
