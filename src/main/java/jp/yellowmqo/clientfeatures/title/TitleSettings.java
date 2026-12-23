package jp.yellowmqo.clientfeatures.title;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

public final class TitleSettings {
    public static boolean enabled = true;
    public static String image = "";
    // 初期設定のパノラマです。同梱の一覧で最も新しい公式パノラマを使うため、一覧へ追加すると初期値も追従します。
    public static final String DEFAULT_PANORAMA = OfficialPanoramas.latest();
    public static String panorama = DEFAULT_PANORAMA;
    public static double blur = 0, speed = 1;
    public static double normalizeBlur(double value) { return normalize(value, 20, 0); }
    public static double normalizeSpeed(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return 1;
        return Math.round(Math.max(0, Math.min(5, value)) * 20) / 20.0;
    }
    public static boolean panoramic(String source) { return "default".equals(source) || OfficialPanoramas.supported(source); }
    public static String panoramaSource() { return panorama.isEmpty() && image.trim().isEmpty() ? "default" : panorama; }
    private static double normalize(double value, double maximum, double fallback) {
        return Double.isNaN(value) || Double.isInfinite(value) ? fallback : Math.round(Math.max(0, Math.min(maximum, value)) * 10) / 10.0;
    }
    private static double readDecimal(String key, double fallback) {
        try { return Double.parseDouble(UnifiedConfig.snapshot().getProperty(key, Double.toString(fallback))); }
        catch (RuntimeException exception) { return fallback; }
    }
    public static boolean horizontal = true;
    private TitleSettings() {}
    public static boolean active() { return TitleCanvasSettings.enabled() && enabled; }
    public static void load() {
        enabled = UnifiedConfig.bool("titlecanvas.background.enabled", true);
        image = UnifiedConfig.snapshot().getProperty("titlecanvas.background.image", "");
        panorama = UnifiedConfig.snapshot().getProperty("titlecanvas.background.panorama", DEFAULT_PANORAMA);
        panorama = OfficialPanoramas.canonical(panorama);
        if (!panorama.isEmpty() && !panorama.equals("default") && !OfficialPanoramas.supported(panorama)) panorama = "default";
        blur = normalizeBlur(readDecimal("titlecanvas.background.blur", 0));
        speed = normalizeSpeed(readDecimal("titlecanvas.background.speed", 1));
        horizontal = UnifiedConfig.bool("titlecanvas.background.horizontal", true);
        save();
    }
    public static void save() {
        Properties values = new Properties();
        values.setProperty("titlecanvas.background.enabled", Boolean.toString(enabled));
        values.setProperty("titlecanvas.background.image", image);
        values.setProperty("titlecanvas.background.panorama", panorama);
        blur = normalizeBlur(blur); speed = normalizeSpeed(speed);
        values.setProperty("titlecanvas.background.blur", Double.toString(blur));
        values.setProperty("titlecanvas.background.speed", Double.toString(speed));
        values.setProperty("titlecanvas.background.horizontal", Boolean.toString(horizontal));
        UnifiedConfig.save("titlecanvas.background", values);
    }
}
