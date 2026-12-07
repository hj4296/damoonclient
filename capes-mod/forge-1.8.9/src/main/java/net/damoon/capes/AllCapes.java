package net.damoon.capes;

import net.damoon.capes.core.Capes;
import net.damoon.capes.core.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;

/** 모든 망토 (Forge 1.8.9) */
@Mod(modid = "allcapes", name = "All Capes", version = Capes.VERSION,
        clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class AllCapes implements Platform {
    public static final Logger LOG = LogManager.getLogger("AllCapes");
    static KeyBinding openKey;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        Capes.init(this);
        openKey = new KeyBinding("key.allcapes.open", Keyboard.KEY_J, "key.categories.allcapes");
        ClientRegistry.registerKeyBinding(openKey);
        CapeEvents events = new CapeEvents();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance().bus().register(events); // 틱 이벤트
    }

    /** 다른 모드(다문 코어 등)가 망토 화면을 열 때 사용 */
    public static GuiScreen screen(GuiScreen parent) {
        return new GuiCapes(parent);
    }

    public static ResourceLocation textureId(String hash) {
        return new ResourceLocation("allcapes", "cape/" + hash);
    }

    /* ---------- Platform ---------- */

    @Override
    public File gameDir() {
        return Minecraft.getMinecraft().mcDataDir;
    }

    @Override
    public String userName() {
        return Minecraft.getMinecraft().getSession().getUsername();
    }

    @Override
    public String userUuid() {
        String id = Minecraft.getMinecraft().getSession().getPlayerID();
        return id == null ? "" : id.replace("-", "").toLowerCase();
    }

    @Override
    public void joinServer(String serverId) throws Exception {
        Minecraft mc = Minecraft.getMinecraft();
        mc.getSessionService().joinServer(mc.getSession().getProfile(), mc.getSession().getToken(), serverId);
    }

    @Override
    public void runOnMainThread(Runnable task) {
        Minecraft.getMinecraft().addScheduledTask(task);
    }

    @Override
    public void registerTexture(String hash, byte[] png) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null) throw new IllegalStateException("그림을 읽지 못함");
        Minecraft.getMinecraft().getTextureManager().loadTexture(textureId(hash), new DynamicTexture(image));
    }

    @Override
    public void log(String message, Throwable error) {
        if (error == null) LOG.info(message);
        else LOG.warn(message, error);
    }
}
