package net.damoon.capes;

import com.mojang.authlib.GameProfile;
import net.damoon.capes.core.Cape;
import net.damoon.capes.core.Capes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiCustomizeSkin;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 1.8.9: 매 틱마다 탭 목록의 플레이어 정보(NetworkPlayerInfo)에 망토 그림을 넣습니다.
 * 3인칭·인벤토리 모두 이 값을 씁니다. 망토를 끄면 원래 망토로 되돌립니다.
 */
public class CapeEvents {
    private static final int SKIN_BUTTON_ID = 0x4A43; // 스킨 사용자 지정 화면에 넣는 버튼
    private final Minecraft mc = Minecraft.getMinecraft();
    private final Field capeField = ReflectionHelper.findField(NetworkPlayerInfo.class, "locationCape", "field_178862_f");
    // 플레이어가 기억해 둔 자기 정보. 서버가 같은 플레이어 정보를 두 번 보내면(1.8.9 싱글플레이 접속 등)
    // 탭 목록의 것과 다른 객체가 될 수 있어서 둘 다 바꿔야 함
    private final Field playerInfoField = ReflectionHelper.findField(AbstractClientPlayer.class, "playerInfo", "field_175157_a");
    private final Map<NetworkPlayerInfo, ResourceLocation> original = new WeakHashMap<NetworkPlayerInfo, ResourceLocation>();

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (AllCapes.openKey.isPressed() && mc.currentScreen == null) {
            mc.displayGuiScreen(new GuiCapes(null));
        }
        NetHandlerPlayClient net = mc.getNetHandler();
        if (net == null || mc.theWorld == null) return;
        try {
            Set<NetworkPlayerInfo> seen = Collections.newSetFromMap(new IdentityHashMap<NetworkPlayerInfo, Boolean>());
            for (NetworkPlayerInfo info : net.getPlayerInfoMap()) {
                if (seen.add(info)) apply(info);
            }
            for (EntityPlayer p : mc.theWorld.playerEntities) {
                if (!(p instanceof AbstractClientPlayer)) continue;
                NetworkPlayerInfo info = (NetworkPlayerInfo) playerInfoField.get(p);
                if (info != null && seen.add(info)) apply(info);
            }
        } catch (Exception ex) {
            AllCapes.LOG.warn("망토 적용 실패", ex);
        }
    }

    private void apply(NetworkPlayerInfo info) throws IllegalAccessException {
        GameProfile gp = info.getGameProfile();
        if (gp == null || gp.getId() == null) return;
        boolean local = mc.thePlayer != null && gp.getId().equals(mc.thePlayer.getUniqueID());
        Cape cape = Capes.forPlayer(gp.getId(), gp.getName(), local);
        ResourceLocation current = (ResourceLocation) capeField.get(info);
        boolean ours = current != null && "allcapes".equals(current.getResourceDomain());
        if (cape != null) {
            ResourceLocation want = AllCapes.textureId(cape.hash);
            if (!want.equals(current)) {
                if (!ours) original.put(info, current);
                capeField.set(info, want);
            }
        } else if (ours) {
            capeField.set(info, original.remove(info));
        }
    }

    @SubscribeEvent
    public void onGuiInit(GuiScreenEvent.InitGuiEvent.Post e) {
        if (e.gui instanceof GuiCustomizeSkin) {
            e.buttonList.add(new GuiButton(SKIN_BUTTON_ID, 6, 6, 96, 20, "✦ 망토 고르기"));
        }
    }

    @SubscribeEvent
    public void onGuiAction(GuiScreenEvent.ActionPerformedEvent.Pre e) {
        if (e.gui instanceof GuiCustomizeSkin && e.button.id == SKIN_BUTTON_ID) {
            mc.displayGuiScreen(new GuiCapes(e.gui));
            e.setCanceled(true);
        }
    }
}
