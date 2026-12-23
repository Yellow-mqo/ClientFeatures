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
    private static final Logger LOG = Logger.getLogger("ClientFeatures");
    private static volatile Snapshot current = new Snapshot(false, DEFAULTS);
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
        current = new Snapshot(Boolean.parseBoolean(properties.getProperty("dawncanvas.enabled", "false")), colors);
        if (!file.exists()) {
            try { save(current.enabled, colors); }
            catch (IOException exception) { LOG.log(Level.WARNING, "設定を保存できません", exception); }
        }
    }

    public static Snapshot snapshot() { return current; }
    public static int[] defaults() { return DEFAULTS.clone(); }

    public static int parseColor(String text) {
        String value = text.trim().replaceFirst("^(#|0[xX])", "");
        if (!value.matches("[0-9a-fA-F]{6}")) throw new IllegalArgumentException("色は6桁の16進数で入力してください");
        return Integer.parseInt(value, 16);
    }

    public static String hex(int color) { return String.format("%06X", color & 0xFFFFFF); }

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
        saveBars(enabled, colors, next, rtmLoading, lowerBarColor(), null, rtmBarColors(), false);
    }
    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, int[] rtmBars) throws IOException {
        saveBars(enabled, colors, next, rtmLoading, lower, null, rtmBars, true);
    }
    public static synchronized void save(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, int third, int[] rtmBars) throws IOException {
        saveBars(enabled, colors, next, rtmLoading, lower, third, rtmBars, true);
    }
    private static void saveBars(boolean enabled, int[] colors, Appearance next, boolean rtmLoading, int lower, Integer third, int[] rtmBars, boolean explicit) throws IOException {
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
        properties.setProperty("dawncanvas.enabled", Boolean.toString(enabled));
        properties.setProperty("dawncanvas.rtmLoading", Boolean.toString(rtmLoading));
        for (int i = 0; i < KEYS.length; i++) properties.setProperty("dawncanvas." + KEYS[i], "0x" + hex(colors[i]));
        UnifiedConfig.update("dawncanvas", properties);
        current = new Snapshot(enabled, colors);
        appearance = next;
    }

    public static Appearance appearance() { return appearance; }
    public static int memoryColor(int original) {
        return current.enabled && memoryDrawing.get() ? appearance.memoryColor(original) : original;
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
        Snapshot value = current;
        if (value.enabled) {
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return value.color(i);
        }
        return original;
    }

    public static int fontColor(int original) {
        Snapshot value = current;
        return value.enabled ? value.color(1) : original;
    }
    public static int fontColor(String text, int original) {
        // メモリ表示の描画中だけ状態色を置換し、同色の背景や通常バーを巻き込みません。
        memoryDrawing.set("Memory Used / Total".equals(text));
        return fontColor(original);
    }

    public static final class Snapshot {
        public final boolean enabled;
        private final int[] colors;
        private Snapshot(boolean enabled, int[] colors) { this.enabled = enabled; this.colors = colors.clone(); }
        public int color(int index) { return colors[index]; }
        public int[] colors() { return colors.clone(); }
    }
}

