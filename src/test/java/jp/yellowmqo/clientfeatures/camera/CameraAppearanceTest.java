package jp.yellowmqo.clientfeatures.camera;

import java.io.File;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** カメラパネルのテーマとハイライトカラーの保存と、どの組み合わせでも文字を読めることを確かめます。 */
public class CameraAppearanceTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Before public void initialize() throws Exception { Theme.initialize(new File(temporary.getRoot(), "features.properties")); }

    @Test public void savesAndFollowsTheMainTheme() throws Exception {
        CameraProfiles profiles = CameraConfig.snapshot();
        assertEquals(BaseTheme.AUTO, profiles.appearance.theme); assertEquals(0xF0A63A, profiles.appearance.highlight);
        CameraStyle.refresh();
        assertEquals(0xFF1E2126, CameraStyle.FILL);
        BaseTheme.save(BaseTheme.LIGHT); CameraStyle.refresh();
        assertEquals(0xFFFFFFFF, CameraStyle.FILL);
        profiles.appearance.theme = BaseTheme.MIDNIGHT; profiles.appearance.highlight = 0x5AA2F5; CameraConfig.save(profiles);
        CameraStyle.refresh();
        assertEquals(0xFF0E1013, CameraStyle.FILL); assertEquals(0xFF5AA2F5, CameraStyle.ACCENT);
        // カメラの有効・無効を切り替えても配色は変わりません。
        CameraConfig.setEnabled(true);
        assertEquals("midnight", UnifiedConfig.snapshot().getProperty(CameraAppearance.THEME_KEY));
        assertEquals("5AA2F5", UnifiedConfig.snapshot().getProperty(CameraAppearance.HIGHLIGHT_KEY));
        Properties broken = new Properties();
        broken.setProperty(CameraAppearance.THEME_KEY, "custom"); broken.setProperty(CameraAppearance.HIGHLIGHT_KEY, "orange");
        assertEquals(BaseTheme.AUTO, CameraAppearance.read(broken).theme); assertEquals(0xF0A63A, CameraAppearance.read(broken).highlight);
    }

    /** ダークと琥珀色の組み合わせは、テーマを選べるようになる前と同じ配色です。 */
    @Test public void darkWithAmberKeepsTheOriginalColors() {
        CameraStyle.apply(BaseTheme.DARK, CameraAppearance.DEFAULT_HIGHLIGHT);
        assertArrayEquals(new int[] {0xFFF0A63A, 0xFFF6B95A, 0xFF1A1410, 0xFFF0A63A, 0xFFF6B95A, 0xFFF0A63A, 0xFF3A2C14},
            new int[] {CameraStyle.ACCENT, CameraStyle.ACCENT_HOVER, CameraStyle.ON_ACCENT, CameraStyle.ACCENT_TEXT, CameraStyle.ACCENT_TEXT_HOVER, CameraStyle.ACCENT_ON_PHOTO, CameraStyle.ARMED_FILL});
        assertArrayEquals(new int[] {0xE00D0F12, 0x12FFFFFF, 0x14FFFFFF, 0xFF3A3F47, 0xFF1E2126, 0xFF2B2F36, 0xFFE6E8EB, 0xFF9AA1A9, 0xFF3A3F46, 0xFF15171B, 0xFF1A0E0D},
            new int[] {CameraStyle.PANEL, CameraStyle.PANEL_EDGE, CameraStyle.DIVIDER, CameraStyle.BORDER, CameraStyle.FILL, CameraStyle.TAB_SELECTED, CameraStyle.TEXT,
                CameraStyle.TEXT_MUTED, CameraStyle.TRACK, CameraStyle.POPUP, CameraStyle.ON_ERROR});
    }

    @Test public void everyCombinationKeepsTextReadable() {
        int[] colors = java.util.Arrays.copyOf(CameraAppearance.HIGHLIGHTS, CameraAppearance.HIGHLIGHTS.length + 4);
        colors[colors.length - 4] = 0x000000; colors[colors.length - 3] = 0xFFFFFF; colors[colors.length - 2] = 0x0000FF; colors[colors.length - 1] = 0xFFFF00;
        for (int theme = BaseTheme.LIGHT; theme <= BaseTheme.MIDNIGHT; theme++) for (int color : colors) {
            CameraStyle.apply(theme, color);
            String name = BaseTheme.name(theme) + " " + Integer.toHexString(color);
            readable(name, CameraStyle.TEXT, CameraStyle.FILL, 7); readable(name, CameraStyle.TEXT, CameraStyle.POPUP_HOVER, 5);
            readable(name, CameraStyle.TEXT_TITLE, CameraStyle.PANEL, 7); readable(name, CameraStyle.TEXT_BRIGHT, CameraStyle.TAB_SELECTED, 6.5);
            readable(name, CameraStyle.TEXT_MUTED, CameraStyle.SLIDER_FILL, 4.5); readable(name, CameraStyle.TEXT_MUTED, CameraStyle.TAB, 4.5);
            readable(name, CameraStyle.ERROR_TEXT, CameraStyle.FILL, 4.5);
            readable(name, CameraStyle.ACCENT_TEXT, CameraStyle.FILL, 4.5); readable(name, CameraStyle.ON_ACCENT, CameraStyle.ACCENT, 4);
        }
        CameraStyle.refresh();
    }
    private static void readable(String name, int text, int back, double least) {
        double contrast = CameraStyle.contrast(text, back);
        assertTrue(name + " " + Integer.toHexString(text) + " / " + Integer.toHexString(back) + ": " + contrast, contrast >= least);
    }
}
