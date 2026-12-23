package jp.yellowmqo.clientfeatures.title;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

// 全体の有効状態を、スキン表示とパノラマの個別設定から分離します。
public final class TitleCanvasSettings {
    private TitleCanvasSettings() {}
    public static boolean enabled() { return UnifiedConfig.bool("titlecanvas.enabled", false); }
    public static void setEnabled(boolean enabled) {
        Properties values = new Properties(), current = UnifiedConfig.snapshot();
        // 同じ分類に含まれる子の設定を維持して、全体のスイッチだけ保存します。
        for (String key : current.stringPropertyNames()) if (key.startsWith("titlecanvas.")) values.setProperty(key, current.getProperty(key));
        values.setProperty("titlecanvas.enabled", Boolean.toString(enabled));
        UnifiedConfig.save("titlecanvas", values);
    }
}
