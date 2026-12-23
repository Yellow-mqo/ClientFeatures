package jp.yellowmqo.clientfeatures.xaerocaves;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import jp.yellowmqo.clientfeatures.core.XaeroTools;

public final class XaeroCaveLayers {
    private static boolean active;

    private XaeroCaveLayers() {}

    public static void initialize() {
        if (!XaeroTools.caveLayersAtStartup() || !Loader.isModLoaded("XaeroWorldMap") || Loader.isModLoaded("xaerocaves")) return;
        ModContainer worldMap = Loader.instance().getIndexedModList().get("XaeroWorldMap");
        if (!"1.14.1.33".equals(worldMap.getVersion())) return;
        active = true;
        FMLCommonHandler.instance().bus().register(new XaeroCaveLayers());
    }

    static boolean active() { return active; }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) MapHooks.tick();
    }
}
