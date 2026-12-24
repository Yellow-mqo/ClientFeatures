package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class Theme {
    public static final String[] KEYS = {"background", "font", "barBackground", "barBorder", "bar"};
    private static final int[] DEFAULTS = {0xFFFFFF, 0x000000, 0xFFFFFF, 0xC0C0C0, 0xCB3D35};
    /** テーマごとの配色です。並びはKEYSと同じで、ライトはForge標準の配色です。バーの上に文字を重ねるため、暗いテーマのバーは暗い色にします。 */
    private static final int[][] SHADES = {DEFAULTS,
        {0x2E2E2E, 0xF0F0F0, 0x3C3C3C, 0x6A6A6A, 0xB8443B},
        {0x1C1C1C, 0xE8E8E8, 0x282828, 0x5A5A5A, 0xA83A32},
        {0x0C0C0C, 0xD0D0D0, 0x171717, 0x3A3A3A, 0x84302A}};
    /** テーマごとの、メモリバーの通常・警告・危険の色です。 */
    private static final int[][] SHADE_MEMORY = {Appearance.defaults().memory(),
        {0x4F7F2E, 0x8F7420, 0xB83A34}, {0x45732A, 0x80681C, 0xA8322E}, {0x365A22, 0x665317, 0x862A26}};
    public static final int DEFAULT_THEME = BaseTheme.AUTO;
    private static final String THEME_KEY = "dawncanvas.theme";
    private static final Logger LOG = Logger.getLogger("ClientFeatures");
    private static volatile Snapshot current = new Snapshot(false, DEFAULTS, DEFAULT_THEME);
    private static File file;
    private static volatile Appearance appearance = Appearance.defaults();
    private static final ThreadLocal<Boolean> memoryDrawing = new ThreadLocal<Boolean>() {
        @Override protected Boolean initialValue() { return false; }
    };

    private Theme() {}

    public static synchronized void initialize(File destination) {
        file = destination;
        File parent = destination.getParentFile();
        StartupAssets.initialize(parent.getName().equals("dawncanvas") || parent.getName().equals("clientfeatures") ? parent.getParentFile() : parent);
        Properties properties = new Properties();
        if (file.isFile()) {
            try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IOException | IllegalArgumentException exception) {
                LOG.log(Level.WARNING, "設定を読み込めないため既定値を使用します", exception);
            }
        }
        try { UnifiedConfig.initialize(destination); }
        catch (IOException exception) { LOG.log(Level.WARNING, "共通設定を読み込めません", exception); }
        properties = UnifiedConfig.normalize(properties);
        appearance = Appearance.read(properties);
        int[] colors = defaults();
        for (int i = 0; i < KEYS.length; i++) {
            try {
                String value = properties.getProperty("dawncanvas." + KEYS[i]);
                if (value != null) colors[i] = parseColor(value);
            } catch (IllegalArgumentException exception) {
                LOG.warning("色の設定が不正なため既定値を使用します: " + KEYS[i]);
            }
        }
        current = new Snapshot(Boolean.parseBoolean(properties.getProperty("dawncanvas.enabled", "false")), colors, readTheme(properties, colors));
        if (!file.exists()) {
            try { save(current, appearance); }
            catch (IOException exception) { LOG.log(Level.WARNING, "設定を保存できません", exception); }
        }
    }

    /** 保存しているテーマです。テーマがなかった版の設定は、色がForge標準のままならライト、変えていればカスタムとして引き継ぎます。 */
    private static int readTheme(Properties properties, int[] colors) {
        int saved = BaseTheme.parse(properties.getProperty(THEME_KEY), Integer.MIN_VALUE);
        if (saved != Integer.MIN_VALUE) return saved;
        boolean colored = false;
        for (String key : properties.stringPropertyNames()) colored |= colorKey(key);
        if (!colored) return DEFAULT_THEME;
        boolean original = java.util.Arrays.equals(colors, DEFAULTS) && java.util.Arrays.equals(appearance.memory(), Appearance.defaults().memory());
        for (String key : new String[] {"barLower", "barThird", "rtm.barUpper", "rtm.barLower"}) original &= extraColor(key, DEFAULTS[4]) == DEFAULTS[4];
        return original ? BaseTheme.LIGHT : BaseTheme.CUSTOM;
    }
    private static boolean colorKey(String key) {
        if (key.startsWith("dawncanvas.memory.") || key.startsWith("dawncanvas.bar") || key.startsWith("dawncanvas.rtm.")) return true;
        return key.equals("dawncanvas.background") || key.equals("dawncanvas.font");
    }

    /** 保存している有効状態・カスタムの色・テーマです。描画にはactive()を使います。 */
    public static Snapshot snapshot() { return current; }
    /** テーマを反映した、実際に描く配色です。 */
    public static Snapshot active() {
        Snapshot value = current;
        int theme = BaseTheme.resolve(value.theme);
        return theme == BaseTheme.CUSTOM ? value : new Snapshot(value.enabled, SHADES[theme], value.theme);
    }
    /** テーマの配色の写しです。設定画面のプレビューに使います。 */
    public static int[] shade(int theme) { return SHADES[theme].clone(); }
    public static int[] shadeMemory(int theme) { return SHADE_MEMORY[theme].clone(); }
    private static boolean custom() { return current.theme == BaseTheme.CUSTOM; }
    /** 実際に描く、進捗バーの上からの3段の色です。 */
    public static int[] activeBars() {
        int bar = active().color(4);
        return custom() ? new int[] {bar, lowerBarColor(), thirdBarColor()} : new int[] {bar, bar, bar};
    }
    /** 実際に描く、RTMの登録画面の上段・下段のバーの色です。 */
    public static int[] activeRtmBars() {
        int bar = active().color(4);
        return custom() ? rtmBarColors() : new int[] {bar, bar};
    }
    /** 標準の画像のままでは黒い文字が背景に沈む、暗いテーマで描くかどうかです。 */
    public static boolean darkShade() {
        int theme = BaseTheme.resolve(current.theme);
        return current.enabled && theme != BaseTheme.CUSTOM && theme != BaseTheme.LIGHT;
    }
    public static int[] defaults() { return DEFAULTS.clone(); }

    public static int parseColor(String text) {
        String value = text.trim().replaceFirst("^(#|0[xX])", "");
        if (!value.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("色は6桁の16進数で入力してください");
        return Integer.parseInt(value, 16);
    }

    public static String hex(int color) { return String.format("%06X", color & 0xFFFFFF); }

    /** 有効・無効だけを変えます。 */
    public static synchronized void setEnabled(boolean enabled) throws IOException { save(new Snapshot(enabled, current.colors, current.theme), appearance); }
    /** 有効状態・色・テーマと画像の指定を書き戻します。段ごとのバーの色は変えません。 */
    public static synchronized void save(Snapshot value, Appearance next) throws IOException {
        saveBars(value.enabled, value.colors, next, rtmLoading(), lowerBarColor(), null, rtmBarColors(), false, value.theme);
    }

    // テーマを指定せずに色を渡す保存は、その色を使うカスタムとして扱います。
    public static synchronized void save(boolean enabled, int[] colors) throws IOException {
        save(enabled, colors, appearance);
    }

    public static synchronized void save(boolean enabled, int[] colors, Appearance next) throws IOException {
        save(enabled, colors, next, rtmLoading());
    }

    public static boolean rtmLoading() { return UnifiedConfig.bool("dawncanvas.rtmLoading", true); }

    public static int lowerBarColor() { return extraColor("barLower"); }
    public static int thirdBarColor() { return extraColor("barThird", lowerBarColor()); }
    public static int[] rtmBarColors() { return new int[] {extraColor("rtm.barUpper"), extraColor("rtm.barLower")}; }
    private static int extraColor(String key) {
        return extraColor(key, current.color(4));
    }
    private static int extraColor(String key, int fallback) {
        String value = UnifiedConfig.snapshot().getProperty("dawncanvas." + key);
        if (value == null) return fallback;
        try { return parseColor(value); }
        catch (IllegalArgumentException exception) { return fallback; }
    }

    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading) throws IOException {
        saveBars(enabled, colors, next, rtmLoading, lowerBarColor(), null, rtmBarColors(), false, BaseTheme.CUSTOM);
    }
    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, int[] rtmBars) throws IOException {
        saveBars(enabled, colors, next, rtmLoading, lower, null, rtmBars, true, BaseTheme.CUSTOM);
    }
    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, int third, int[] rtmBars) throws IOException {
        save(enabled, colors, next, rtmLoading, lower, third, rtmBars, BaseTheme.CUSTOM);
    }
    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, int third, int[] rtmBars, int theme) throws IOException {
        saveBars(enabled, colors, next, rtmLoading, lower, third, rtmBars, true, theme);
    }
    private static void saveBars(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, Integer third, int[] rtmBars, boolean explicit, int theme) throws IOException {
        if (file == null) throw new IOException("設定ファイルが初期化されていません");
        if (colors.length != KEYS.length) throw new IllegalArgumentException("色の項目数が不正です");
        Properties properties = new Properties();
        Properties previous = UnifiedConfig.snapshot();
        if (explicit || previous.containsKey("dawncanvas.barLower")) properties.setProperty("dawncanvas.barLower", "0x" + hex(lower));
        String thirdColor = third == null ? previous.getProperty("dawncanvas.barThird") : "0x" + hex(third);
        if (thirdColor != null) properties.setProperty("dawncanvas.barThird", thirdColor);
        if (explicit || previous.containsKey("dawncanvas.rtm.barUpper")) properties.setProperty("dawncanvas.rtm.barUpper", "0x" + hex(rtmBars[0]));
        if (explicit || previous.containsKey("dawncanvas.rtm.barLower")) properties.setProperty("dawncanvas.rtm.barLower", "0x" + hex(rtmBars[1]));
        next.write(properties);
        properties.setProperty(THEME_KEY, BaseTheme.key(theme));
        properties.setProperty("dawncanvas.enabled", Boolean.toString(enabled));
        properties.setProperty("dawncanvas.rtmLoading", Boolean.toString(rtmLoading));
        for (int i = 0; i < KEYS.length; i++) properties.setProperty("dawncanvas." + KEYS[i], "0x" + hex(colors[i]));
        UnifiedConfig.update("dawncanvas", properties);
        current = new Snapshot(enabled, colors, theme);
        appearance = next;
    }

    public static Appearance appearance() { return appearance; }
    public static int memoryColor(int original) {
        if (!current.enabled || !memoryDrawing.get()) return original;
        int theme = BaseTheme.resolve(current.theme);
        return (theme == BaseTheme.CUSTOM ? appearance : new Appearance("", "", SHADE_MEMORY[theme])).memoryColor(original);
    }
    public static String resolveString(String key, String original) {
        if (!current.enabled) return original;
        String path = "logoTexture".equals(key) ? appearance.logo : "forgeTexture".equals(key) ? appearance.forge : "";
        if (path.isEmpty()) return original;
        if (StartupAssets.available(path)) return StartupAssets.resourceLocation(path);
        LOG.warning("起動画像を読み込めないため元の画像を使用します: " + path);
        return original;
    }

    public static int resolveColor(String key, int original) {
        Snapshot value = active();
        if (value.enabled) {
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return value.color(i);
        }
        return original;
    }

    public static int fontColor(int original) {
        Snapshot value = active();
        return value.enabled ? value.color(1) : original;
    }
    public static int fontColor(String text, int original) {
        // メモリ表示の描画中だけ状態色を置換し、同色の背景や通常バーを巻き込みません。
        memoryDrawing.set("Memory Used / Total".equals(text));
        return fontColor(original);
    }

    public static final class Snapshot {
        public final boolean enabled;
        /** 選んでいるテーマ(BaseThemeの番号)です。 */
        public final int theme;
        private final int[] colors;
        private Snapshot(boolean enabled, int[] colors, int theme) { this.enabled = enabled; this.colors = colors.clone(); this.theme = theme; }
        public int color(int index) { return colors[index]; }
        public int[] colors() { return colors.clone(); }
    }
}

