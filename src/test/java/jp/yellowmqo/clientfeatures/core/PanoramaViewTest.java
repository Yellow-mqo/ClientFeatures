package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import jp.yellowmqo.clientfeatures.title.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PanoramaViewTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void allBlurLevelsUseDirectRenderingAndHorizontalModeKeepsPitchLevel() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        TitleCanvasSettings.setEnabled(true);
        boolean enabled = TitleSettings.enabled, horizontal = TitleSettings.horizontal;
        double blur = TitleSettings.blur; String panorama = TitleSettings.panorama;
        try {
            TitleSettings.enabled = true; TitleSettings.panorama = "26.3"; TitleSettings.blur = 0;
            assertTrue(PanoramaView.direct());
            TitleSettings.horizontal = true;
            for (float pitch : new float[] {-5, 0, 20, 45}) assertEquals(0, PanoramaView.pitch(pitch), 0);
            TitleSettings.horizontal = false; assertEquals(45, PanoramaView.pitch(45), 0);
            TitleSettings.blur = 1; assertTrue(PanoramaView.direct());
            TitleSettings.enabled = false; TitleSettings.horizontal = true; assertEquals(20, PanoramaView.pitch(20), 0);
        } finally { TitleSettings.enabled = enabled; TitleSettings.horizontal = horizontal; TitleSettings.blur = blur; TitleSettings.panorama = panorama; }
    }
    @Test public void horizontalModePersistsAndFramingPreservesAspectRatio() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        TitleSettings.horizontal = true; TitleSettings.save(); TitleSettings.horizontal = false; TitleSettings.load();
        assertTrue(TitleSettings.horizontal);
        double horizontal = Math.tan(Math.toRadians(PanoramaView.verticalFov(2560, 1369)) / 2) * 2560 / 1369;
        assertEquals(Math.sqrt(3) * 120 / 128, horizontal, 0.00001);
        assertTrue(PanoramaView.verticalFov(1369, 2560) < 120);
    }
}
