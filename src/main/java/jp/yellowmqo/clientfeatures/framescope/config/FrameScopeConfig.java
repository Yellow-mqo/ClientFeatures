package jp.yellowmqo.clientfeatures.framescope.config;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

public final class FrameScopeConfig {
    // 初期設定: FPS表示と半透明の背景を有効にします。
    public static final boolean DEFAULT_ENABLED = true, DEFAULT_SHOW_BACKGROUND = true;
    public static final int DEFAULT_BACKGROUND_COLOR = 0x40000000;
    public static boolean enabled = DEFAULT_ENABLED, textShadow = true, showBackground = DEFAULT_SHOW_BACKGROUND;
    public static OverlayPosition position = OverlayPosition.TOP_LEFT;
    public static int offsetX = 4, offsetY = 4, windowSeconds = 60, warmupSeconds = 3;
    public static int instantaneousUpdateIntervalMillis = 100, updateIntervalMillis = 250;
    public static int textColor = 0xFFFFFF, backgroundColor = DEFAULT_BACKGROUND_COLOR;
    public static int scale = 100, freeX = -1, freeY = -1;
    private FrameScopeConfig() {}
    public static long updateNanos(int millis) { return millis * 1_000_000L; }
    public static void load() {
        enabled = UnifiedConfig.bool("framescope.display.enabled", DEFAULT_ENABLED);
        textShadow = UnifiedConfig.bool("framescope.display.textShadow", true);
        showBackground = UnifiedConfig.bool("framescope.display.showBackground", DEFAULT_SHOW_BACKGROUND);
        position = OverlayPosition.parse(UnifiedConfig.snapshot().getProperty("framescope.display.position", "TOP_LEFT"));
        offsetX = UnifiedConfig.integer("framescope.display.offsetX", 4, 0, 1000);
        offsetY = UnifiedConfig.integer("framescope.display.offsetY", 4, 0, 1000);
        windowSeconds = UnifiedConfig.integer("framescope.statistics.windowSeconds", 60, 5, 300);
        warmupSeconds = UnifiedConfig.integer("framescope.statistics.warmupSeconds", 3, 0, 30);
        instantaneousUpdateIntervalMillis = UnifiedConfig.integer("framescope.statistics.instantaneousUpdateIntervalMillis", 100, 25, 1000);
        updateIntervalMillis = UnifiedConfig.integer("framescope.statistics.updateIntervalMillis", 250, 50, 2000);
        textColor = color("textColor", 0xFFFFFF, 6) & 0xFFFFFF;
        backgroundColor = color("backgroundColor", DEFAULT_BACKGROUND_COLOR, 8);
        scale = UnifiedConfig.integer("framescope.display.scale", 100, 50, 200);
        freeX = UnifiedConfig.integer("framescope.display.freeX", -1, -1, 10000);
        freeY = UnifiedConfig.integer("framescope.display.freeY", -1, -1, 10000);
        save();
    }
    private static int color(String key, int fallback, int digits) {
        try {
            String value = UnifiedConfig.snapshot().getProperty("framescope.display." + key, "").replaceFirst("^(#|0[xX])", "");
            if (value.isEmpty() || value.length() > digits) return fallback;
            return (int) Long.parseLong(value, 16);
        } catch (RuntimeException exception) { return fallback; }
    }
    public static void save() {
        Properties properties = new Properties();
        properties.setProperty("framescope.display.enabled", Boolean.toString(enabled));
        properties.setProperty("framescope.display.textShadow", Boolean.toString(textShadow));
        properties.setProperty("framescope.display.showBackground", Boolean.toString(showBackground));
        properties.setProperty("framescope.display.position", position.name());
        properties.setProperty("framescope.display.offsetX", Integer.toString(offsetX));
        properties.setProperty("framescope.display.offsetY", Integer.toString(offsetY));
        properties.setProperty("framescope.display.textColor", String.format("%06X", textColor & 0xFFFFFF));
        properties.setProperty("framescope.display.backgroundColor", String.format("%08X", backgroundColor));
        properties.setProperty("framescope.display.scale", Integer.toString(scale));
        properties.setProperty("framescope.display.freeX", Integer.toString(freeX));
        properties.setProperty("framescope.display.freeY", Integer.toString(freeY));
        properties.setProperty("framescope.statistics.windowSeconds", Integer.toString(windowSeconds));
        properties.setProperty("framescope.statistics.warmupSeconds", Integer.toString(warmupSeconds));
        properties.setProperty("framescope.statistics.instantaneousUpdateIntervalMillis", Integer.toString(instantaneousUpdateIntervalMillis));
        properties.setProperty("framescope.statistics.updateIntervalMillis", Integer.toString(updateIntervalMillis));
        UnifiedConfig.save("framescope", properties);
    }
}
