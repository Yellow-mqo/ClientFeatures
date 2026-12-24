package jp.yellowmqo.clientfeatures.core;

import java.util.Properties;

/** Xaeroの地図への追加機能をまとめる分類です。分類全体と各機能の有効状態を分けて保存します。 */
public final class XaeroTools {
    public static final String TITLE = "Xaero Tools", CAVE_LAYERS_TITLE = "Cave Layers", JAPANESE_TITLE = "Japanese Support";
    static final String SECTION = "xaerotools";
    static final String ENABLED_KEY = SECTION + ".enabled", CAVE_LAYERS_KEY = SECTION + ".caveLayers", WAYPOINTS_KEY = SECTION + ".waypoints";
    public static final boolean DEFAULT_ENABLED = true, DEFAULT_CAVE_LAYERS = true, DEFAULT_WAYPOINTS = false;

    // クラス変換と、地下地図の記録処理は起動時の値にそろえます。
    private static boolean caveLayersAtStartup = DEFAULT_ENABLED && DEFAULT_CAVE_LAYERS;
    private static boolean waypointsAtStartup = DEFAULT_ENABLED && DEFAULT_WAYPOINTS;

    private XaeroTools() {}

    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    public static boolean caveLayersEnabled() { return UnifiedConfig.bool(CAVE_LAYERS_KEY, DEFAULT_CAVE_LAYERS); }
    public static boolean waypointsEnabled() { return UnifiedConfig.bool(WAYPOINTS_KEY, DEFAULT_WAYPOINTS); }
    /** 分類全体と機能の両方が有効なときだけ、Xaeroの日本語対応とウェイポイントの自由な色を使います。 */
    public static boolean waypointsActive() { return enabled() && waypointsEnabled(); }

    public static void setEnabled(boolean value) { save(value, caveLayersEnabled(), waypointsEnabled()); }
    public static void setFeatures(boolean caveLayers, boolean waypoints) { save(enabled(), caveLayers, waypoints); }

    private static void save(boolean enabled, boolean caveLayers, boolean waypoints) {
        Properties values = new Properties();
        values.setProperty(ENABLED_KEY, Boolean.toString(enabled));
        values.setProperty(CAVE_LAYERS_KEY, Boolean.toString(caveLayers));
        values.setProperty(WAYPOINTS_KEY, Boolean.toString(waypoints));
        UnifiedConfig.save(SECTION, values);
    }

    static void captureStartup() {
        caveLayersAtStartup = enabled() && caveLayersEnabled();
        waypointsAtStartup = enabled() && waypointsEnabled();
    }
    public static boolean caveLayersAtStartup() { return caveLayersAtStartup; }
    /** 自由な色は、起動時に有効なときだけ使えます。 */
    public static boolean waypointsAtStartup() { return waypointsAtStartup; }
}
