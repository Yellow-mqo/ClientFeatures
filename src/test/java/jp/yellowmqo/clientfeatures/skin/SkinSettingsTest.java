package jp.yellowmqo.clientfeatures.skin;

import java.io.File;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SkinSettingsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void expandedSizeRangeSurvivesSaveAndReloadWithoutTouchingOtherFeatures() throws Exception {
        File file = new File(folder.getRoot(), "clientfeatures.properties");
        UnifiedConfig.initialize(file);
        Properties other = new Properties(); other.setProperty("dawncanvas.color.background", "123456");
        UnifiedConfig.update("dawncanvas", other);
        for (int requested : new int[] {10, 20, 80, 90, 160, 200}) {
            SkinSettings.scale = requested; SkinSettings.save();
            UnifiedConfig.initialize(file); SkinSettings.load();
            assertEquals(requested, SkinSettings.scale);
            assertEquals("123456", UnifiedConfig.snapshot().getProperty("dawncanvas.color.background"));
        }
        for (int requested : new int[] {-1, 1000}) {
            Properties invalid = new Properties(); invalid.setProperty("titlecanvas.skin.scale", Integer.toString(requested));
            UnifiedConfig.update("titlecanvas.skin", invalid); SkinSettings.load();
            assertEquals(requested < 10 ? 10 : 200, SkinSettings.scale);
        }
    }
}
