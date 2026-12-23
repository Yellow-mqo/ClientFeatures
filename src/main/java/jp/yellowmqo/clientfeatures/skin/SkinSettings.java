package jp.yellowmqo.clientfeatures.skin;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

public final class SkinSettings {
    // 初期設定: 正面を向いたまま、75%の大きさで表示します。
    public static final boolean DEFAULT_FOLLOW_MOUSE = false;
    public static final int DEFAULT_SCALE = 75;
    public static boolean enabled = true, showName = true, followMouse = DEFAULT_FOLLOW_MOUSE, right;
    public static int scale = DEFAULT_SCALE;
    public static final int MIN_SCALE = 10, MAX_SCALE = 200;
    private SkinSettings() {}
    public static boolean active() { return jp.yellowmqo.clientfeatures.title.TitleCanvasSettings.enabled() && enabled; }
    public static void load() {
        enabled = UnifiedConfig.bool("titlecanvas.skin.enabled", true);
        showName = UnifiedConfig.bool("titlecanvas.skin.showName", true);
        followMouse = UnifiedConfig.bool("titlecanvas.skin.followMouse", DEFAULT_FOLLOW_MOUSE);
        right = UnifiedConfig.bool("titlecanvas.skin.right", false);
        scale = UnifiedConfig.integer("titlecanvas.skin.scale", SkinSettings.DEFAULT_SCALE, MIN_SCALE, MAX_SCALE);
        save();
    }
    public static void save() {
        scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
        Properties properties = new Properties();
        properties.setProperty("titlecanvas.skin.enabled", Boolean.toString(enabled));
        properties.setProperty("titlecanvas.skin.showName", Boolean.toString(showName));
        properties.setProperty("titlecanvas.skin.followMouse", Boolean.toString(followMouse));
        properties.setProperty("titlecanvas.skin.right", Boolean.toString(right));
        properties.setProperty("titlecanvas.skin.scale", Integer.toString(scale));
        UnifiedConfig.save("titlecanvas.skin", properties);
    }
}
