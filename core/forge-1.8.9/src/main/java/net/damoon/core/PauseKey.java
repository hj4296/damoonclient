package net.damoon.core;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * 게임 메뉴(일시정지) 키를 조작 설정에서 바꿀 수 있게 함.
 * <ul>
 *   <li>기본값(ESC)이거나 '없음'이면 원래와 똑같이 동작</li>
 *   <li>다른 키로 바꾸면 게임 중에는 그 키로 메뉴가 열리고, ESC로는 열리지 않음</li>
 *   <li>메뉴가 열린 상태에서 그 키를 다시 누르면 게임으로 돌아감</li>
 *   <li>ESC는 인벤토리·채팅 같은 화면을 닫는 용도로는 그대로 쓰임</li>
 * </ul>
 */
public class PauseKey {
    private final Minecraft mc = Minecraft.getMinecraft();
    /** 이 클래스가 직접 메뉴를 여는 중 (ESC 막기 대상이 아님) */
    private boolean opening;
    /** ESC로 열리려던 메뉴를 막으면서 같이 멈춘 소리를 다시 켜야 함 */
    private boolean resumeSounds;

    /** 바꾼 키 코드. ESC 이거나 지정하지 않았으면 0 (= 원래 동작) */
    private static int customKey() {
        int k = DamoonCore.pauseKey.getKeyCode();
        return k == Keyboard.KEY_ESCAPE ? 0 : k;
    }

    /** 게임 중 ESC로 메뉴가 열리는 것을 막음 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onGuiOpen(GuiOpenEvent e) {
        if (opening || customKey() == 0 || mc.currentScreen != null || !(e.gui instanceof GuiIngameMenu)) return;
        // 지금 처리 중인 입력이 ESC 누름일 때만 (창 밖으로 나갈 때의 자동 일시정지 등은 그대로 둠)
        if (!Keyboard.isCreated() || Keyboard.getEventKey() != Keyboard.KEY_ESCAPE || !Keyboard.getEventKeyState()) return;
        e.gui = null;
        // 바닐라는 메뉴를 연 직후 싱글플레이 소리를 멈추므로, 이번 틱 끝에 다시 켬
        IntegratedServer server = mc.getIntegratedServer();
        resumeSounds = mc.isSingleplayer() && server != null && !server.getPublic();
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (resumeSounds) {
            resumeSounds = false;
            if (mc.currentScreen == null) mc.getSoundHandler().resumeSounds();
        }
        // 바꾼 키로 메뉴 열기 (ESC면 바닐라가 이미 처리했으므로 쌓인 입력만 비움)
        while (DamoonCore.pauseKey.isPressed()) {
            if (customKey() != 0 && mc.currentScreen == null && mc.theWorld != null) {
                opening = true;
                try {
                    mc.displayInGameMenu();
                } finally {
                    opening = false;
                }
            }
        }
    }

    /** 메뉴가 열린 상태에서 바꾼 키(키보드)를 다시 누르면 닫기 */
    @SubscribeEvent
    public void onGuiKey(GuiScreenEvent.KeyboardInputEvent.Pre e) {
        int k = customKey();
        if (k <= 0 || !(e.gui instanceof GuiIngameMenu) || !Keyboard.getEventKeyState()) return;
        int key = Keyboard.getEventKey() == 0 ? Keyboard.getEventCharacter() + 256 : Keyboard.getEventKey();
        if (key == k) {
            close();
            e.setCanceled(true);
        }
    }

    /** 마우스 버튼으로 바꿨을 때도 같은 버튼으로 닫기 */
    @SubscribeEvent
    public void onGuiMouse(GuiScreenEvent.MouseInputEvent.Pre e) {
        int k = customKey();
        if (k >= 0 || !(e.gui instanceof GuiIngameMenu) || !Mouse.getEventButtonState()) return;
        if (Mouse.getEventButton() == k + 100) {
            close();
            e.setCanceled(true);
        }
    }

    private void close() {
        mc.displayGuiScreen(null);
        if (mc.currentScreen == null) mc.setIngameFocus();
    }
}
