package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** RTMの線路と路線図を全画面地図に表示する機能の設定です。モデルの選択は共通で、テーマと線の太さは地図のMODごとに持ちます。 */
public final class RailMap {
    public static final String TITLE = "Rail Map";
    static final String SECTION = "railmap", PREFIX = SECTION + ".", ENABLED_KEY = PREFIX + "enabled";
    public static final boolean DEFAULT_ENABLED = false;

    /** 表示の設定を別々に持つ、地図のMODです。 */
    public enum Target {
        JOURNEYMAP("JourneyMap"), XAERO("Xaero");
        public final String label;
        Target(String label) { this.label = label; }
        String prefix() { return PREFIX + name().toLowerCase(Locale.ROOT) + "."; }
    }

    // クラス変換と、線路の記録は起動時の値にそろえます。
    private static boolean atStartup = DEFAULT_ENABLED;
    private static final RailMapOptions[] options = {RailMapOptions.DEFAULT, RailMapOptions.DEFAULT};
    private static volatile int revision = -1, version;
    private RailMap() {}

    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    static void captureStartup() { atStartup = enabled(); }
    public static boolean atStartup() { return atStartup; }

    /** その地図での今の設定です。線路を読む処理から何度も呼ぶため、設定が変わるまで読み取った結果を使い回します。 */
    public static RailMapOptions options(Target target) {
        synchronized (options) {
            int now = UnifiedConfig.revision();
            if (revision != now) {
                Properties values = UnifiedConfig.snapshot();
                Map<String, Boolean> before = options[0].models;
                for (Target each : Target.values()) {
                    RailMapOptions next = RailMapOptions.read(values, PREFIX, each.prefix());
                    if (!next.equals(options[each.ordinal()])) options[each.ordinal()] = next;
                }
                if (!options[0].models.equals(before)) version++;
                revision = now;
            }
            return options[target.ordinal()];
        }
    }
    /** モデルの選択が変わるたびに増えます。 */
    public static int version() { options(Target.XAERO); return version; }

    /** ほかの設定は、書かれているまま残します。 */
    public static void setEnabled(boolean value) {
        Properties saved = UnifiedConfig.snapshot(), values = new Properties();
        for (String key : saved.stringPropertyNames()) if (key.startsWith(PREFIX)) values.setProperty(key, saved.getProperty(key));
        values.setProperty(ENABLED_KEY, Boolean.toString(value));
        UnifiedConfig.save(SECTION, values);
    }
    /** 地図ごとの表示の設定と、共通のモデルの選択をまとめて保存します。モデルの選択は、どちらも同じものを渡します。 */
    public static void setOptions(RailMapOptions journeyMap, RailMapOptions xaero) {
        if (!journeyMap.models.equals(xaero.models)) throw new IllegalArgumentException("モデルの選択は共通です");
        Properties values = new Properties();
        values.setProperty(ENABLED_KEY, Boolean.toString(enabled()));
        journeyMap.write(values, Target.JOURNEYMAP.prefix()); xaero.write(values, Target.XAERO.prefix());
        for (Map.Entry<String, Boolean> model : xaero.models.entrySet()) values.setProperty(PREFIX + RailMapOptions.MODEL + model.getKey(), model.getValue().toString());
        UnifiedConfig.save(SECTION, values);
    }

    /** Xaero Toolsの1機能だった、0.32.2以前の設定のキーかどうかです。 */
    static boolean old(String key) { return key.equals("xaerotools.railMap") || key.startsWith("xaerotools.railMap."); }
    /** 0.32.2以前の設定を、今のキーへ移します。1つだったテーマと線の太さは、両方の地図へ引き継ぎます。今のキーの値があれば、そちらを残します。 */
    static void migrate(Properties old, Properties result) {
        for (String key : old.stringPropertyNames()) {
            if (!old(key)) continue;
            String value = old.getProperty(key), part = key.equals("xaerotools.railMap") ? "" : key.substring("xaerotools.railMap.".length());
            // 以前はXaero Tools全体の有効化も必要だったため、実際に動いていたかどうかを引き継ぎます。
            if (part.isEmpty()) put(old, result, ENABLED_KEY, Boolean.toString(Boolean.parseBoolean(value) && Boolean.parseBoolean(old.getProperty("xaerotools.enabled", "true"))));
            else if (part.startsWith(RailMapOptions.MODEL)) put(old, result, PREFIX + part, value);
            // 0.31.36以前は、地図の背景と駅名の背景を別々に保存していました。画面で広い、地図の背景のほうを引き継ぎます。
            else if (part.equals("theme") || part.equals("railWidth") || part.equals("mapBackground") && !old.containsKey("xaerotools.railMap.theme"))
                for (Target target : Target.values()) put(old, result, target.prefix() + (part.equals("mapBackground") ? "theme" : part), value);
        }
    }
    private static void put(Properties old, Properties result, String key, String value) { if (!old.containsKey(key)) result.setProperty(key, value); }

    /** 0.31.7以前に別のファイルへ保存していた設定を、1回だけ引き継ぎます。同じファイルを今は別の設定に使うため、以前の項目があるときだけ読みます。 */
    public static void importOld(File old) {
        if (!old.isFile()) return;
        for (String key : UnifiedConfig.snapshot().stringPropertyNames()) if (key.startsWith(PREFIX) && !key.equals(ENABLED_KEY)) return;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(old.toPath())) {
            values.load(input);
            boolean found = values.containsKey("routeBackground") || values.containsKey("width");
            for (String key : values.stringPropertyNames()) found |= key.startsWith(RailMapOptions.MODEL);
            if (!found) return;
            RailMapOptions options = RailMapOptions.old(values);
            setOptions(options, options);
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            System.err.println("[ClientFeatures] Rail Mapの以前の設定を引き継げません: " + exception);
        }
    }
}
