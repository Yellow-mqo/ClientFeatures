package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.nio.file.Files;
import java.util.Properties;

/** Xaeroの地図への追加機能をまとめる分類です。分類全体と各機能の有効状態を分けて保存します。 */
public final class XaeroTools {
    public static final String TITLE = "Xaero Tools", CAVE_LAYERS_TITLE = "Cave Layers", JAPANESE_TITLE = "Japanese Support", RAIL_MAP_TITLE = "Rail Map";
    static final String SECTION = "xaerotools";
    static final String ENABLED_KEY = SECTION + ".enabled", CAVE_LAYERS_KEY = SECTION + ".caveLayers", WAYPOINTS_KEY = SECTION + ".waypoints",
        RAIL_MAP_KEY = SECTION + ".railMap", RAIL_MAP_PREFIX = RAIL_MAP_KEY + ".";
    public static final boolean DEFAULT_ENABLED = true, DEFAULT_CAVE_LAYERS = true, DEFAULT_WAYPOINTS = false, DEFAULT_RAIL_MAP = false;

    // クラス変換と、地下地図・線路の記録処理は起動時の値にそろえます。
    private static boolean caveLayersAtStartup = DEFAULT_ENABLED && DEFAULT_CAVE_LAYERS;
    private static boolean railMapAtStartup = DEFAULT_ENABLED && DEFAULT_RAIL_MAP;
    private static boolean waypointsAtStartup = DEFAULT_ENABLED && DEFAULT_WAYPOINTS;

    private XaeroTools() {}

    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    public static boolean caveLayersEnabled() { return UnifiedConfig.bool(CAVE_LAYERS_KEY, DEFAULT_CAVE_LAYERS); }
    public static boolean waypointsEnabled() { return UnifiedConfig.bool(WAYPOINTS_KEY, DEFAULT_WAYPOINTS); }
    public static boolean railMapEnabled() { return UnifiedConfig.bool(RAIL_MAP_KEY, DEFAULT_RAIL_MAP); }
    /** 分類全体と機能の両方が有効なときだけ、Xaeroの日本語対応とウェイポイントの自由な色を使います。 */
    public static boolean waypointsActive() { return enabled() && waypointsEnabled(); }

    public static void setEnabled(boolean value) { save(value, caveLayersEnabled(), waypointsEnabled(), railMapEnabled()); }
    public static void setFeatures(boolean caveLayers, boolean waypoints, boolean railMap) { save(enabled(), caveLayers, waypoints, railMap); }

    /** 有効・無効とRail Mapの設定を、まとめて保存します。 */
    public static void setFeatures(boolean caveLayers, boolean waypoints, boolean railMap, RailMapOptions options) { save(enabled(), caveLayers, waypoints, railMap, options); }

    private static volatile RailMapOptions railMapOptions = RailMapOptions.DEFAULT;
    private static volatile int railMapRevision = -1, railMapVersion;
    /** Rail Mapの今の設定です。線路を読む処理から何度も呼ぶため、設定が変わるまで読み取った結果を使い回します。 */
    public static RailMapOptions railMapOptions() {
        if (railMapRevision == UnifiedConfig.revision()) return railMapOptions;
        synchronized (XaeroTools.class) {
            int revision = UnifiedConfig.revision();
            RailMapOptions before = railMapOptions, next = RailMapOptions.read(UnifiedConfig.snapshot(), RAIL_MAP_PREFIX);
            if (!next.equals(before)) {
                railMapOptions = next;
                if (!next.models.equals(before.models)) railMapVersion++;
            }
            railMapRevision = revision;
            return railMapOptions;
        }
    }
    /** モデルの選択が変わるたびに増えます。 */
    public static int railMapVersion() { railMapOptions(); return railMapVersion; }
    /** 0.31.7以前に別のファイルへ保存していたRail Mapの設定を、1回だけ引き継ぎます。 */
    public static void importRailMap(File old) {
        if (!old.isFile() || UnifiedConfig.hasSection(RAIL_MAP_KEY)) return;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(old.toPath())) {
            values.load(input);
            setFeatures(caveLayersEnabled(), waypointsEnabled(), railMapEnabled(), RailMapOptions.old(values));
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            System.err.println("[ClientFeatures] Rail Mapの以前の設定を引き継げません: " + exception);
        }
    }

    private static void save(boolean enabled, boolean caveLayers, boolean waypoints, boolean railMap) {
        // 変えていないRail Mapの設定は、初期値のまま書き出しません。
        save(enabled, caveLayers, waypoints, railMap, UnifiedConfig.hasSection(RAIL_MAP_KEY) ? railMapOptions() : null);
    }
    private static void save(boolean enabled, boolean caveLayers, boolean waypoints, boolean railMap, RailMapOptions options) {
        Properties values = new Properties();
        values.setProperty(ENABLED_KEY, Boolean.toString(enabled));
        values.setProperty(CAVE_LAYERS_KEY, Boolean.toString(caveLayers));
        values.setProperty(WAYPOINTS_KEY, Boolean.toString(waypoints));
        values.setProperty(RAIL_MAP_KEY, Boolean.toString(railMap));
        if (options != null) options.write(values, RAIL_MAP_PREFIX);
        UnifiedConfig.save(SECTION, values);
    }

    static void captureStartup() {
        caveLayersAtStartup = enabled() && caveLayersEnabled();
        railMapAtStartup = enabled() && railMapEnabled();
        waypointsAtStartup = enabled() && waypointsEnabled();
    }
    public static boolean caveLayersAtStartup() { return caveLayersAtStartup; }
    public static boolean railMapAtStartup() { return railMapAtStartup; }
    /** 自由な色は、起動時に有効なときだけ使えます。 */
    public static boolean waypointsAtStartup() { return waypointsAtStartup; }
}
