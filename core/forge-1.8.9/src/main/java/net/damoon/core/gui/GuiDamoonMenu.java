package net.damoon.core.gui;

import net.damoon.core.Config;
import net.damoon.core.DamoonCore;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.common.Loader;

import java.io.IOException;

/** 오른쪽 Shift로 여는 Damoon 메뉴: 기능 켜기/끄기 + HUD 위치 편집 */
public class GuiDamoonMenu extends GuiScreen {
    private static final int EDIT = 100, DONE = 101, CAPES = 102;
    private final GuiScreen parent;

    public GuiDamoonMenu(GuiScreen parent) {
        this.parent = parent;
    }

    private static String label(String[] m) {
        boolean on = Config.on(m[0]);
        return (on ? "§a● " : "§7○ ") + "§f" + m[1] + (on ? "  §a켜짐" : "  §7꺼짐");
    }

    private int top() {
        return Math.max(48, this.height / 2 - 90);
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int cols = 2, bw = 150, gap = 6;
        int x0 = this.width / 2 - (cols * bw + gap) / 2, y0 = top();
        String[][] mods = Config.MODULES;
        for (int i = 0; i < mods.length; i++) {
            this.buttonList.add(new GuiButton(i, x0 + (i % cols) * (bw + gap), y0 + (i / cols) * 24, bw, 20, label(mods[i])));
        }
        int by = y0 + ((mods.length + 1) / cols) * 24 + 10;
        int totalW = cols * bw + gap, third = (totalW - 2 * gap) / 3;
        GuiButton edit = new GuiButton(EDIT, x0, by, third, 20, "✥ HUD 위치 편집");
        edit.enabled = this.mc.thePlayer != null;
        this.buttonList.add(edit);
        GuiButton capes = new GuiButton(CAPES, x0 + third + gap, by, third, 20, "✦ 망토");
        capes.enabled = Loader.isModLoaded("allcapes");
        this.buttonList.add(capes);
        this.buttonList.add(new GuiButton(DONE, x0 + 2 * (third + gap), by, totalW - 2 * (third + gap), 20, "완료"));
    }

    @Override
    protected void actionPerformed(GuiButton b) throws IOException {
        if (b.id == EDIT) {
            this.mc.displayGuiScreen(new GuiHudEdit(this));
        } else if (b.id == CAPES) {
            GuiScreen s = capesScreen(this);
            if (s != null) {
                Config.save();
                this.mc.displayGuiScreen(s);
            }
        } else if (b.id == DONE) {
            close();
        } else if (b.id >= 0 && b.id < Config.MODULES.length) {
            Config.toggle(Config.MODULES[b.id][0]);
            b.displayString = label(Config.MODULES[b.id]);
        }
    }

    /** "모든 망토" 모드(allcapes)가 있으면 그 화면을 열어 줌. 없으면 null */
    static GuiScreen capesScreen(GuiScreen parent) {
        if (!Loader.isModLoaded("allcapes")) return null;
        try {
            return (GuiScreen) Class.forName("net.damoon.capes.AllCapes").getMethod("screen", GuiScreen.class).invoke(null, parent);
        } catch (Throwable t) {
            DamoonCore.LOG.warn("망토 화면을 열지 못함", t);
            return null;
        }
    }

    @Override
    protected void keyTyped(char c, int key) throws IOException {
        if (key == 1) close();
    }

    private void close() {
        Config.save();
        this.mc.displayGuiScreen(parent);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (this.mc.theWorld == null) this.drawGradientRect(0, 0, this.width, this.height, 0xFF0B0D14, 0xFF1A2030);
        else drawRect(0, 0, this.width, this.height, 0xA0080A10);
        int y = top() - 30;
        this.drawCenteredString(this.fontRendererObj, "§lDAMOON §r§6CLIENT", this.width / 2, y, 0xFFFFFF);
        this.drawCenteredString(this.fontRendererObj, "줌: C (휠로 배율)  ·  메뉴: 오른쪽 Shift  ·  v" + DamoonCore.VERSION,
                this.width / 2, y + 13, 0x8B93A7);
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (GuiButton b : this.buttonList) {
            if (b.id == CAPES && !b.enabled && b.isMouseOver()) {
                this.drawHoveringText(java.util.Arrays.asList("망토 모드(모든 망토)가 설치돼 있지 않아요.",
                        "§7다문 런처로 실행하면 자동으로 설치돼요"), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
