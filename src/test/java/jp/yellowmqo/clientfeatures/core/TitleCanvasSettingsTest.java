package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import jp.yellowmqo.clientfeatures.gui.Feature;
import jp.yellowmqo.clientfeatures.gui.FeatureRegistry;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import jp.yellowmqo.clientfeatures.title.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TitleCanvasSettingsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void parentSwitchPreservesEveryChildCombinationAcrossSaveAndReload() throws Exception {
        File file = new File(temporary.getRoot(), "features.properties");
        for (boolean skin : new boolean[] {false, true}) for (boolean panorama : new boolean[] {false, true}) {
            UnifiedConfig.initialize(file); TitleCanvasSettings.setEnabled(true);
            SkinSettings.load(); TitleSettings.load();
            SkinSettings.enabled = skin; SkinSettings.scale = 75; SkinSettings.save();
            TitleSettings.enabled = panorama; TitleSettings.speed = 2.5; TitleSettings.save();
            Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf("TitleCanvas"));
            feature.setEnabled(false);
            assertFalse(feature.enabled()); assertEquals(skin, SkinSettings.enabled); assertEquals(panorama, TitleSettings.enabled);
            assertFalse(SkinSettings.active()); assertFalse(TitleSettings.active()); assertFalse(PanoramaView.active());
            assertEquals(0x80FFFFFF, TitleOverlay.color(0x80FFFFFF));
            UnifiedConfig.initialize(file); SkinSettings.load(); TitleSettings.load();
            assertFalse(feature.enabled()); assertEquals(skin, SkinSettings.enabled); assertEquals(panorama, TitleSettings.enabled);
            assertEquals(75, SkinSettings.scale); assertEquals(2.5, TitleSettings.speed, 0);
            feature.setEnabled(true);
            assertTrue(feature.enabled()); assertEquals(skin, SkinSettings.active()); assertEquals(panorama, TitleSettings.active());
        }
    }
}
