package jp.yellowmqo.clientfeatures.camera;

import java.util.Locale;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.BaseTheme;

/** カメラパネルのテーマと強調色です。 */
final class CameraAppearance {
    static final String THEME_KEY = "camera.panel.theme", HIGHLIGHT_KEY = "camera.panel.highlight";
    static final int DEFAULT_THEME = BaseTheme.AUTO, DEFAULT_HIGHLIGHT = 0xF0A63A;
    /** 選んでいるテーマ(BaseThemeの番号)と、強調色(RGB)です。 */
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
