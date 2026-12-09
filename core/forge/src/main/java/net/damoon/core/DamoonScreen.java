package net.damoon.core;

import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.Ui;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;

/** 공통 화면(Ui)을 마인크래프트 화면으로 감쌈 */
public final class DamoonScreen extends GuiScreen {
    public final Ui ui;

    public DamoonScreen(Ui ui) {
        this.ui = ui;
        ui.self = this;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        ui.resize(this.width, this.height);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        ui.render(new DrawImpl(), mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) throws IOException {
        ui.mouseClicked(x, y, button);
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        ui.mouseReleased(x, y, button);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        ui.mouseDragged(x, y, button);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int x = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int y = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            ui.mouseScrolled(x, y, wheel > 0 ? 1 : -1);
        }
    }

    @Override
    protected void keyTyped(char c, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) {
            ui.escape();
            return;
        }
        if (key == Keyboard.KEY_BACK) {
            ui.backspace();
            return;
        }
        if (ui instanceof MenuUi && key == DamoonCore.menuKey.getKeyCode()) {
            ui.close();
            return;
        }
        if (c >= 32 && c != 127) ui.charTyped(c);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return ui.pausesGame();
    }
}
