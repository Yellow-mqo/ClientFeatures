package jp.yellowmqo.clientfeatures.core;

import cpw.mods.fml.relauncher.IFMLLoadingPlugin;
import java.io.File;
import java.util.Map;

@IFMLLoadingPlugin.Name("ClientFeatures")
@IFMLLoadingPlugin.MCVersion("1.7.10")
@IFMLLoadingPlugin.SortingIndex(1001)
@IFMLLoadingPlugin.TransformerExclusions({"jp.yellowmqo.clientfeatures.core.", "jp.yellowmqo.clientfeatures.chat.core."})
public final class LoadingPlugin implements IFMLLoadingPlugin {
    static boolean obfuscated;

    @Override public String[] getASMTransformerClass() {
        return new String[] {SplashTransformer.class.getName(), TitleTransformer.class.getName(), "jp.yellowmqo.clientfeatures.chat.core.ChatTransformer",
            SignPictureTransformer.class.getName(), RtmLoadingTransformer.class.getName(), RtmLampTransformer.class.getName(), RtmInventoryTransformer.class.getName(), RtmGuiTransformer.class.getName(),
            KeySettingsTransformer.class.getName(), HotbarSelectionTransformer.class.getName(), BrightnessTransformer.class.getName(),
            XaeroMapTransformer.class.getName(), XaeroRailTransformer.class.getName(), XaeroWaypointTransformer.class.getName(), CameraWorldTransformer.class.getName(), SkinFetchingTransformer.class.getName(), LoginRecoveryTransformer.class.getName(),
            SoundChannelTransformer.class.getName(), CameraSoundTransformer.class.getName(), TomSerialTransformer.class.getName()};
    }
    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public String getAccessTransformerClass() { return null; }

    @Override public void injectData(Map<String, Object> data) {
        obfuscated = Boolean.TRUE.equals(data.get("runtimeDeobfuscationEnabled"));
        File config = new File((File) data.get("mcLocation"), "config");
        File unified;
        try {
            unified = ConfigLayout.prepare(config);
        } catch (java.io.IOException exception) { throw new IllegalStateException("設定を移行できません", exception); }
        Theme.initialize(unified);
        XaeroTools.captureStartup();
        RailMap.captureStartup();
    }
}

