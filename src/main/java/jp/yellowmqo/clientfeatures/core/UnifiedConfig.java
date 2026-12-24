package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;

// 起動前にも使用するため、Minecraftのクラスに依存しない設定管理です。
public final class UnifiedConfig {
    private static File file;
    private static Properties values = new Properties();
    private static Properties editingOriginal;
    /** 値が変わるたびに増えます。読み取った結果を使い回せるかどうかの判定に使います。 */
    private static volatile int revision;
    private UnifiedConfig() {}
    public static synchronized void initialize(File destination) throws IOException {
        Properties loaded = new Properties();
        if (destination.isFile()) try (Reader reader = Files.newBufferedReader(destination.toPath(), StandardCharsets.UTF_8)) { loaded.load(reader); }
        loaded = normalize(loaded);
        file = destination; values = loaded; editingOriginal = null; revision++;
    }
    private static final java.util.Set<String> OLD_CAPE_KEYS = new java.util.HashSet<String>(java.util.Arrays.asList("minecraftfixes.capeStyle",
        "minecraftfixes.capeWind", "minecraftfixes.capeMovement", "minecraftfixes.capeGravityVector", "minecraftfixes.capeGravity", "minecraftfixes.capeHeightMultiplier"));
    // 旧名称は読み込み時だけ扱い、保存時にはゲーム内の機能名に統一します。
    static Properties normalize(Properties old) {
        Properties result = new Properties();
        for (String key : old.stringPropertyNames()) {
            // Rail MapはXaero Toolsから独立した機能にしました。
            if (RailMap.old(key)) continue;
            String renamed = key;
            if (key.startsWith("startup.")) renamed = "dawncanvas." + key.substring(8);
            else if (key.startsWith("skinpreview.")) renamed = "titlecanvas.skin." + key.substring(12);
            else if (key.startsWith("titlebackground.")) renamed = "titlecanvas.background." + key.substring(16);
            else if (key.startsWith("chatshift.")) renamed = "rtmtools." + key.substring("chatshift.".length());
            // Xaero Cave LayersはXaero Toolsの個別機能にしました。
            else if (key.equals("xaerocaves.enabled")) renamed = "xaerotools.caveLayers";
            // 計算機はChat LayoutからUtilitiesへ移しました。
            else if (key.startsWith("chatlayout.calculator")) renamed = calculatorKey(key.substring("chatlayout.calculator".length()));
            // 明るさ補正は独立した機能からUtilitiesへ移しました。
            else if (key.startsWith("brightnessboost.")) renamed = "utilities.brightnessBoost." + key.substring("brightnessboost.".length());
            // マントの揺れは作り直し、項目を分割数・重力・風にまとめました。
            else if (key.equals("minecraftfixes.waveyCapes")) renamed = "minecraftfixes.capeFix";
            else if (OLD_CAPE_KEYS.contains(key)) {
                String value = old.getProperty(key).trim();
                // 揺れない動き方と風の有無だけは、今の項目へ引き継ぎます。
                if (key.equals("minecraftfixes.capeMovement") && value.equals("RIGID") && !old.containsKey("minecraftfixes.capeSway")) result.setProperty("minecraftfixes.capeSway", "false");
                if (key.equals("minecraftfixes.capeWind") && value.equals("WAVES") && !old.containsKey("minecraftfixes.capeWindPercent")) result.setProperty("minecraftfixes.capeWindPercent", "50");
                continue;
            }
            // 削除した日本語入力機能の設定は読み込まず、次の保存で消します。
            else if (key.startsWith("japaneseinput.") || key.startsWith("mapleinput.")) continue;
            String value = old.getProperty(old.containsKey(renamed) ? renamed : key);
            // 以前はChat Layout全体の有効化も必要だったため、実際に表示していたかどうかを引き継ぎます。
            if (key.equals("chatlayout.calculator") && !old.containsKey(renamed))
                value = Boolean.toString(Boolean.parseBoolean(value) && Boolean.parseBoolean(old.getProperty("chatlayout.enabled")));
            result.setProperty(renamed, value);
        }
        RailMap.migrate(old, result);
        return result;
    }
    /** Chat Layoutにあった計算機のキーの残りの部分から、Utilitiesのキーを返します。テーマ名のない色はダークの色です。 */
    private static String calculatorKey(String part) {
        if (part.isEmpty()) return "utilities.calculator.enabled";
        if (part.equals("OperatorColor") || part.equals("EqualsColor")) return "utilities.calculator.dark" + part;
        return "utilities.calculator." + Character.toLowerCase(part.charAt(0)) + part.substring(1);
    }
    public static synchronized Properties snapshot() { Properties copy = new Properties(); copy.putAll(values); return copy; }
    public static int revision() { return revision; }
    public static synchronized boolean hasSection(String section) {
        for (String key : values.stringPropertyNames()) if (key.startsWith(section + ".")) return true;
        return false;
    }
    public static synchronized void update(String section, Properties properties) throws IOException {
        if (file == null) throw new IOException("設定ファイルが初期化されていません");
        Properties merged = snapshot();
        for (String key : new TreeSet<String>(merged.stringPropertyNames())) if (key.startsWith(section + ".")) merged.remove(key);
        for (String key : properties.stringPropertyNames()) {
            if (!key.startsWith(section + ".")) throw new IllegalArgumentException("設定の分類が一致しません");
            merged.setProperty(key, properties.getProperty(key));
        }
        if (editingOriginal != null) { values = merged; revision++; return; }
        persist(merged);
        values = merged; revision++;
    }
    public static synchronized void beginEditing() {
        if (editingOriginal != null) throw new IllegalStateException("設定はすでに編集中です");
        editingOriginal = snapshot();
    }
    public static synchronized boolean editing() { return editingOriginal != null; }
    public static synchronized void restoreEditing() {
        if (editingOriginal == null) throw new IllegalStateException("設定の編集が開始されていません");
        values = new Properties(); values.putAll(editingOriginal); revision++;
    }
    public static synchronized void cancelEditing() {
        restoreEditing(); editingOriginal = null;
    }
    public static synchronized void commitEditing() throws IOException {
        if (editingOriginal == null) throw new IllegalStateException("設定の編集が開始されていません");
        persist(values); editingOriginal = null;
    }
    private static void persist(Properties merged) throws IOException {
        if (file == null) throw new IOException("設定ファイルが初期化されていません");
        Files.createDirectories(file.toPath().getParent());
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(temporary.toPath(), StandardCharsets.UTF_8)) {
            writer.write("# Client Features 機能別設定\n# ゲーム終了中に編集してください。\n# MOD全体の設定ではなく、各機能の有効状態と詳細設定を保存します。\n");
            String[] prefixes = {"general", "dawncanvas", "framescope", "rtmtools", "titlecanvas", "titlecanvas.skin", "titlecanvas.background", "camera", "minif3", "railmap", "xaerotools", "minecraftfixes", "chatlayout", "utilities"};
            String[] titles = {"本体設定: 共通のテーマ", "DawnCanvas: 起動画面", "FrameScope: FPSの計測と表示", "RTM Tools: 運転席の操作と画面の補正", "TitleCanvas: 全体の有効状態", "TitleCanvas: スキン表示", "TitleCanvas: パノラマ", "Camera: 撮影設定とプリセット", "Mini F3: ワールド情報", "Rail Map: 線路と路線図の地図", "Xaero Tools: 地下地図・日本語対応", "Minecraft Fixes: Minecraft本体の不具合修正", "Chat Layout: チャットの顔表示・表示位置", "Utilities: 明るさ補正・計算機・保存したホットバー・検索欄の操作"};
            TreeSet<String> remaining = new TreeSet<String>(merged.stringPropertyNames());
            for (int i = 0; i < prefixes.length; i++) {
                writer.write("\n# --- " + titles[i] + " ---\n");
                for (String key : new TreeSet<String>(remaining)) if (key.startsWith(prefixes[i] + ".")
                    && (!prefixes[i].equals("titlecanvas") || key.indexOf('.', prefixes[i].length() + 1) < 0)) {
                    writeEntry(writer, key, merged.getProperty(key)); remaining.remove(key);
                }
            }
            if (!remaining.isEmpty()) writer.write("\n# --- その他 ---\n");
            for (String key : remaining) writeEntry(writer, key, merged.getProperty(key));
        }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    private static void writeEntry(Writer writer, String key, String value) throws IOException {
        Properties single = new Properties(); single.setProperty(key, value);
        StringWriter buffer = new StringWriter(); single.store(buffer, null);
        String entry = buffer.toString(); writer.write(entry.substring(entry.indexOf('\n') + 1));
    }
    public static synchronized boolean bool(String key, boolean fallback) {
        String value = values.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }
    public static int integer(String key, int fallback, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(snapshot().getProperty(key)))); }
        catch (RuntimeException exception) { return fallback; }
    }
    public static void save(String section, Properties properties) {
        try { update(section, properties); }
        catch (IOException exception) { throw new IllegalStateException("設定を保存できません", exception); }
    }
}
