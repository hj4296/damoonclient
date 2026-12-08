package net.damoon.core;

import com.mojang.blaze3d.platform.NativeImage;
import net.damoon.core.common.Offline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;

/** 오프라인 계정이 런처에서 올린 스킨을 내 캐릭터에 입힘 */
public final class OfflineSkin {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("damoon", "offline_skin");
    private static ClientAsset.Texture texture;
    private static boolean tried;

    private OfflineSkin() {}

    /** 내 계정이면 올린 스킨으로 바꾼 값, 아니면 그대로 */
    public static PlayerSkin apply(UUID id, PlayerSkin skin) {
        Minecraft mc = Minecraft.getInstance();
        if (skin == null || !Offline.isSelf(id, mc.getUser().getProfileId())) return skin;
        ClientAsset.Texture t = texture();
        if (t == null) return skin;
        return new PlayerSkin(t, skin.cape(), skin.elytra(), Offline.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE, skin.secure());
    }

    private static ClientAsset.Texture texture() {
        if (tried || !Minecraft.getInstance().isSameThread()) return texture;
        tried = true;
        byte[] png = Offline.skin();
        if (png == null) return null;
        try {
            NativeImage image = NativeImage.read(png);
            Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(() -> "damoon offline skin", image));
            texture = new ClientAsset.ResourceTexture(ID, ID);
        } catch (Exception e) {
            DamoonCore.LOG.warn("[Damoon] 올린 스킨을 불러오지 못했어요", e);
        }
        return texture;
    }
}
