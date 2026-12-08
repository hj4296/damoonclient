package net.damoon.core;

import net.damoon.core.common.Offline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.UUID;

/** 오프라인 계정이 런처에서 올린 스킨을 내 캐릭터에 입힘 */
public final class OfflineSkin {
    private static final ResourceLocation ID = new ResourceLocation("damoon", "offline_skin");
    private static ResourceLocation texture;
    private static boolean tried;
    private static UUID self;
    private static boolean selfRead;

    private OfflineSkin() {}

    /** 이 플레이어가 오프라인 계정인 나인지 (UUID 를 못 읽으면 이름으로) */
    public static boolean isSelf(UUID id, String name) {
        if (!selfRead) {
            selfRead = true;
            try {
                self = Minecraft.getMinecraft().getSession().getProfile().getId();
            } catch (Exception ignored) {
                self = null;
            }
        }
        if (self != null) return Offline.isSelf(id, self);
        return Offline.active() && name != null && name.equals(Minecraft.getMinecraft().getSession().getUsername());
    }

    /** 올린 스킨 그림 (없거나 아직 못 불렀으면 null) */
    public static ResourceLocation texture() {
        if (tried || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return texture;
        tried = true;
        byte[] png = Offline.skin();
        if (png == null) return null;
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) return null;
            Minecraft.getMinecraft().getTextureManager().loadTexture(ID, new DynamicTexture(image));
            texture = ID;
        } catch (Exception e) {
            DamoonCore.LOG.warn("[Damoon] 올린 스킨을 불러오지 못했어요", e);
        }
        return texture;
    }
}
