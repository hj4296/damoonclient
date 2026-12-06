package net.damoon.core;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 게임 메뉴(일시정지) 키를 조작 설정에서 바꿀 수 있게 함. (조작 → 키 설정 → 기타)
 * <ul>
 *   <li>기본값(ESC)이거나 '없음'이면 원래와 똑같이 동작</li>
 *   <li>다른 키로 바꾸면 게임 중에는 그 키로 메뉴가 열리고, ESC로는 열리지 않음</li>
 *   <li>메뉴가 열린 상태에서 그 키를 다시 누르면 게임으로 돌아감</li>
 *   <li>ESC는 인벤토리·채팅 같은 화면을 닫는 용도로는 그대로 쓰임</li>
 * </ul>
 * ESC로 메뉴가 열리는 바닐라 코드는 {@link net.damoon.core.mixin.KeyboardHandlerMixin} 에서 막음.
 */
public final class PauseKey {
    public static KeyMapping key;

    private PauseKey() {}

    static void register() {
        key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.damoon.pause", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_ESCAPE, KeyMapping.Category.MISC));
    }

    /** ESC 가 아닌 다른 키로 바꿨는지 ('없음'이면 ESC 로 취급) */
    public static boolean custom() {
        if (key == null) return false;
        InputConstants.Key k = KeyBindingHelper.getBoundKeyOf(key);
        if (k.equals(InputConstants.UNKNOWN)) return false;
        return !(k.getType() == InputConstants.Type.KEYSYM && k.getValue() == GLFW.GLFW_KEY_ESCAPE);
    }

    /** 바닐라의 'ESC → 게임 메뉴' 를 그대로 둘지 */
    public static boolean escOpensMenu() {
        return !custom();
    }

    /** 틱마다: 바꾼 키(키보드·마우스)로 메뉴 열기. ESC 면 바닐라가 이미 열었으므로 쌓인 입력만 비움 */
    static void tick(Minecraft mc) {
        while (key.consumeClick()) {
            if (custom() && mc.screen == null && mc.level != null) mc.pauseGame(false);
        }
    }

    /** 게임 메뉴가 열려 있을 때 바꾼 키를 누르면 닫음. 닫았으면 true */
    public static boolean closeWithKey(KeyEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!custom() || !(mc.screen instanceof PauseScreen) || !key.matches(event)) return false;
        mc.screen.onClose();
        return true;
    }

    /** 마우스 버튼으로 바꿨을 때 같은 버튼으로 닫음. 닫았으면 true */
    public static boolean closeWithMouse(int button) {
        Minecraft mc = Minecraft.getInstance();
        if (!custom() || !(mc.screen instanceof PauseScreen)) return false;
        InputConstants.Key k = KeyBindingHelper.getBoundKeyOf(key);
        if (k.getType() != InputConstants.Type.MOUSE || k.getValue() != button) return false;
        mc.screen.onClose();
        return true;
    }
}
