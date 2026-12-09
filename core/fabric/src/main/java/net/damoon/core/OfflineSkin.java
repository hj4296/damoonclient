package net.damoon.core;

import com.mojang.blaze3d.platform.NativeImage;
import net.damoon.core.common.Offline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
//#if MC >= 1.21.9
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
//#elseif MC >= 1.20.2
import net.minecraft.client.resources.PlayerSkin;
//#endif

import java.io.ByteArrayInputStream;
import java.util.UUID;

/** 오프라인 계정이 런처에서 올린 스킨을 내 캐릭터에 입힘 */
public final class OfflineSkin {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("damoon", "offline_skin");
    private static boolean tried, loaded;

    private OfflineSkin() {}

    /** 이 플레이어가 내 오프라인 계정이고, 올린 스킨을 쓸 수 있는지 */
    private static boolean mine(UUID id) {
        return id != null && Offline.isSelf(id, GameImpl.selfId(Minecraft.getInstance())) && load();
    }

//#if MC >= 1.21.9
    /** 내 계정이면 올린 스킨으로 바꾼 값, 아니면 그대로 */
    public static PlayerSkin apply(UUID id, PlayerSkin skin) {
        if (skin == null || !mine(id)) return skin;
        return new PlayerSkin(new ClientAsset.ResourceTexture(ID, ID), skin.cape(), skin.elytra(),
                Offline.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE, skin.secure());
    }
//#elseif MC >= 1.20.2
    /** 내 계정이면 올린 스킨으로 바꾼 값, 아니면 그대로 */
    public static PlayerSkin apply(UUID id, PlayerSkin skin) {
        if (skin == null || !mine(id)) return skin;
        return new PlayerSkin(ID, null, skin.capeTexture(), skin.elytraTexture(),
                Offline.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, skin.secure());
    }
//#else
    /** 내 계정이면 올린 스킨 그림, 아니면 그대로 */
    public static Identifier texture(UUID id, Identifier orig) {
        return mine(id) ? ID : orig;
    }

    /** 내 계정이면 올린 스킨의 팔 모양("slim"/"default"), 아니면 그대로 */
    public static String model(UUID id, String orig) {
        return mine(id) ? (Offline.slim() ? "slim" : "default") : orig;
    }
//#endif

    /** 올린 스킨을 게임 그림으로 한 번만 등록 (그림 그리는 스레드에서만) */
    private static boolean load() {
        if (tried || !Minecraft.getInstance().isSameThread()) return loaded;
        tried = true;
        byte[] png = Offline.skin();
        if (png == null) return false;
        try {
            NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
//#if MC >= 1.21.5
            Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(() -> "damoon offline skin", image));
//#else
            Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(image));
//#endif
            loaded = true;
        } catch (Exception e) {
            DamoonCore.LOG.warn("[Damoon] 올린 스킨을 불러오지 못했어요", e);
        }
        return loaded;
    }
}
