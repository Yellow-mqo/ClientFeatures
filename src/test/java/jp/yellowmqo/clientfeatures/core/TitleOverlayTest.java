package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import jp.yellowmqo.clientfeatures.title.TitleCanvasSettings;
import jp.yellowmqo.clientfeatures.title.TitleOverlay;
import jp.yellowmqo.clientfeatures.title.TitleSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TitleOverlayTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void removesBothWhiteAndBlackTintAndRestoresThemWhenDisabled() throws Exception {
        // 背景の補正はTitleCanvas全体のスイッチにも従うため、他のテストが残した設定に頼らず一時ファイルで有効にします。
        UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties"));
        TitleCanvasSettings.setEnabled(true);
        boolean enabled = TitleSettings.enabled;
        try {
            int[] colors = {0x80FFFFFF, 0x00FFFFFF, 0, 0x80000000};
            TitleSettings.enabled = true;
            for (int color : colors) assertEquals(0, TitleOverlay.color(color));
            TitleSettings.enabled = false;
            for (int color : colors) assertEquals(color, TitleOverlay.color(color));
            TitleSettings.enabled = true; TitleCanvasSettings.setEnabled(false);
            for (int color : colors) assertEquals(color, TitleOverlay.color(color));
        } finally { TitleSettings.enabled = enabled; }
    }
}
