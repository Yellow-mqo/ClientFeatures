package jp.yellowmqo.clientfeatures.camera;

import java.util.Locale;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.BaseTheme;

/** カメラパネルのテーマとハイライトカラーです。 */
final class CameraAppearance {
    static final String THEME_KEY = "camera.panel.theme", HIGHLIGHT_KEY = "camera.panel.highlight";
    static final int DEFAULT_THEME = BaseTheme.AUTO, DEFAULT_HIGHLIGHT = 0xF0A63A;
    /** 設定画面に並べる色です。先頭が初期値の琥珀色です。 */
    static final int[] HIGHLIGHTS = {DEFAULT_HIGHLIGHT, 0xF0645A, 0xF07AB0, 0xA98BF5, 0x5AA2F5, 0x45C4D6, 0x6CC66A, 0xC8CCD0};
    static final String[] HIGHLIGHT_NAMES = {"琥珀色", "赤", "ピンク", "紫", "青", "水色", "緑", "無彩色"};
    /** 選んでいるテーマ(BaseThemeの番号)と、ハイライトカラー(RGB)です。 */
    int theme = DEFAULT_THEME, highlight = DEFAULT_HIGHLIGHT;

    void write(Properties values) {
        values.setProperty(THEME_KEY, BaseTheme.key(theme));
        values.setProperty(HIGHLIGHT_KEY, String.format(Locale.ROOT, "%06X", highlight));
    }
    static CameraAppearance read(Properties values) {
        CameraAppearance result = new CameraAppearance();
        int theme = BaseTheme.parse(values.getProperty(THEME_KEY), DEFAULT_THEME);
        if (theme != BaseTheme.CUSTOM) result.theme = theme;
        String color = values.getProperty(HIGHLIGHT_KEY, "").trim();
        if (color.matches("#?[0-9A-Fa-f]{6}")) result.highlight = Integer.parseInt(color.replace("#", ""), 16);
        return result;
    }
}
