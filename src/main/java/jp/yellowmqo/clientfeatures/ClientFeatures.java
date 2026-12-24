package jp.yellowmqo.clientfeatures;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import jp.yellowmqo.clientfeatures.gui.OptionsEntry;
import net.minecraftforge.common.MinecraftForge;

@Mod(modid = "clientfeatures", name = "Client Features", version = BuildInfo.VERSION,
        dependencies = "after:XaeroWorldMap;after:XaeroMinimap;after:journeymap",
        acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
public final class ClientFeatures {
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        if (event.getSide().isClient() && IntegratedFeatures.skinPreview != null) {
            preloadSkin();
        }
    }
    @Mod.EventHandler public void initialize(FMLInitializationEvent event) {
        if (event.getSide().isClient()) {
            MinecraftForge.EVENT_BUS.register(new OptionsEntry());
            MinecraftForge.EVENT_BUS.register(new jp.yellowmqo.clientfeatures.gui.SettingsSession());
            jp.yellowmqo.clientfeatures.fixes.LoginRecoveryHooks login = new jp.yellowmqo.clientfeatures.fixes.LoginRecoveryHooks();
            MinecraftForge.EVENT_BUS.register(login);
            cpw.mods.fml.common.FMLCommonHandler.instance().bus().register(login);
            IntegratedFeatures.initialize();
            preloadSkin();
        }
    }
    private static void preloadSkin() {
        try { IntegratedFeatures.skinPreview.preload(); }
        catch (RuntimeException | LinkageError exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/SkinPreview").debug("スキンの先行取得はタイトル画面で再試行します", exception);
        }
    }
}










