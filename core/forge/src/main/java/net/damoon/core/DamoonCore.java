package net.damoon.core;

import net.damoon.core.common.Damoon;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

@Mod(modid = DamoonCore.MODID, name = "Damoon Core", version = DamoonCore.VERSION,
//#if MC >= 1.12
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12,1.12.2]")
//#elseif MC >= 1.11
        clientSideOnly = true, acceptedMinecraftVersions = "[1.11,1.11.2]")
//#elseif MC >= 1.10
        clientSideOnly = true, acceptedMinecraftVersions = "[1.10,1.10.2]")
//#elseif MC >= 1.9
        clientSideOnly = true, acceptedMinecraftVersions = "[1.9,1.9.4]")
//#else
        clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
//#endif
public class DamoonCore {
    public static final String MODID = "damoon";
    public static final String VERSION = Damoon.VERSION;
    public static final Logger LOG = LogManager.getLogger("Damoon");

    public static KeyBinding zoomKey;
    public static KeyBinding menuKey;
    public static KeyBinding freelookKey;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        Damoon.init(new PlatformImpl(), new GameImpl());
        zoomKey = new KeyBinding("key.damoon.zoom", Keyboard.KEY_C, "key.categories.damoon");
        menuKey = new KeyBinding("key.damoon.menu", Keyboard.KEY_RSHIFT, "key.categories.damoon");
        freelookKey = new KeyBinding("key.damoon.freelook", Keyboard.KEY_LMENU, "key.categories.damoon");
        ClientRegistry.registerKeyBinding(zoomKey);
        ClientRegistry.registerKeyBinding(menuKey);
        ClientRegistry.registerKeyBinding(freelookKey);

        Events events = new Events();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance().bus().register(events); // 틱 이벤트 (같은 버스면 중복 등록은 무시됨)
        Bench.init();
    }
}
