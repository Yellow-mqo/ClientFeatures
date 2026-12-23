package jp.yellowmqo.clientfeatures.capes;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CapeSettingsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void limitsValuesAndFallsBackToDefaults() {
        assertEquals(new CapeSettings(true, 16, 100, 0), CapeSettings.defaults());
        CapeSettings low = new CapeSettings(false, -5, 0, -1), high = new CapeSettings(true, 999, 999, 999);
        assertEquals(2, low.segments); assertEquals(20, low.gravity); assertEquals(0, low.wind);
        assertEquals(16, high.segments); assertEquals(200, high.gravity); assertEquals(100, high.wind);
        Properties broken = new Properties();
        broken.setProperty(CapeSettings.SEGMENTS_KEY, "abc"); broken.setProperty(CapeSettings.GRAVITY_KEY, "");
        assertEquals(CapeSettings.defaults(), CapeSettings.read(broken));
    }
    @Test public void writesAndReadsBack() {
        CapeSettings settings = new CapeSettings(false, 5, 40, 70);
        Properties values = new Properties(); settings.write(values);
        assertEquals(4, values.size());
        assertEquals(settings, CapeSettings.read(values)); assertEquals(settings.hashCode(), CapeSettings.read(values).hashCode());
        assertNotEquals(settings, new CapeSettings(true, 5, 40, 70)); assertNotEquals(settings, new CapeSettings(false, 5, 40, 71));
    }
    @Test public void reusesTheResultUntilTheConfigurationChanges() throws Exception {
        UnifiedConfig.initialize(folder.newFile("features.properties"));
        CapeSettings first = CapeSettings.current();
        assertEquals(CapeSettings.defaults(), first); assertSame(first, CapeSettings.current());
        CapeSettings changed = new CapeSettings(false, 3, 150, 25);
        Properties values = new Properties(); changed.write(values); UnifiedConfig.save("minecraftfixes", values);
        assertEquals(changed, CapeSettings.current()); assertSame(CapeSettings.current(), CapeSettings.current());
    }
}
