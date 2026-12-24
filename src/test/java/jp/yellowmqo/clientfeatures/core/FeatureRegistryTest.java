package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import jp.yellowmqo.clientfeatures.gui.Feature;
import jp.yellowmqo.clientfeatures.gui.FeatureRegistry;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class FeatureRegistryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    // 共通一覧は機能名のアルファベット順(大文字小文字を区別しない)に並べ、後から登録した機能も名前順の位置に入ります。
    @Test public void featuresAreListedAlphabeticallyIncludingLaterRegistrations() {
        java.util.List<String> titles = new java.util.ArrayList<String>();
        for (Feature feature : FeatureRegistry.all()) titles.add(feature.title());
        java.util.List<String> sorted = new java.util.ArrayList<String>(titles);
        java.util.Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        assertEquals(sorted, titles);
        assertEquals(java.util.Arrays.asList("Camera", "Chat Layout", "DawnCanvas", "Keyboard",
            "Minecraft Fixes", "Mini F3", "Rail Map", "RTM Tools", "TitleCanvas", "Utilities", "Xaero Tools"), titles);
        java.util.List<Feature> list = new java.util.ArrayList<Feature>(FeatureRegistry.all());
        Feature later = list.get(list.size() - 1);
        java.util.Collections.reverse(list);
        java.util.Collections.sort(list, FeatureRegistry.ORDER);
        assertEquals(FeatureRegistry.all(), list);
        assertEquals(list.size() - 1, FeatureRegistry.indexOf(later.title()));
        assertEquals(-1, FeatureRegistry.indexOf("missing"));
    }
    @Test public void allFeaturesToggleAndPersistThroughTheSameRegistry() throws Exception {
        File file = new File(temporary.getRoot(), "config/clientfeatures/clientfeatures.properties");
        Theme.initialize(file); FrameScopeConfig.load(); jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); RtmToolsSettings.load(); SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        WorldInfoConfig.load();
        assertEquals(11, FeatureRegistry.all().size());
        for (Feature feature : FeatureRegistry.all()) assertEquals(feature.title(),
            // 初期設定で有効なのはXaero Tools・Minecraft Fixes・Utilitiesだけです。
            feature.title().equals(XaeroTools.TITLE) || feature.title().equals(jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE)
                || feature.title().equals(jp.yellowmqo.clientfeatures.utilities.Utilities.TITLE), feature.enabled());
        for (Feature feature : FeatureRegistry.all()) { feature.setEnabled(false); assertFalse(feature.title(), feature.enabled()); }
        Theme.initialize(file); FrameScopeConfig.load(); jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); RtmToolsSettings.load(); SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        WorldInfoConfig.load();
        for (Feature feature : FeatureRegistry.all()) assertFalse(feature.title(), feature.enabled());
        for (Feature feature : FeatureRegistry.all()) { feature.setEnabled(true); assertTrue(feature.title(), feature.enabled()); }
        Theme.initialize(file); FrameScopeConfig.load(); jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); RtmToolsSettings.load(); SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        WorldInfoConfig.load();
        for (Feature feature : FeatureRegistry.all()) assertTrue(feature.title(), feature.enabled());
    }
}
