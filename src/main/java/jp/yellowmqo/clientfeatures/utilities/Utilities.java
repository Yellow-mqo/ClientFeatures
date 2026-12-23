package jp.yellowmqo.clientfeatures.utilities;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/** 便利な道具をまとめる分類です。分類全体と各機能の有効状態を分けて保存します。 */
public final class Utilities {
    public static final String TITLE = "Utilities", SAVED_HOTBARS_TITLE = "Saved Hotbars", SEARCH_FOCUS_TITLE = "Search Focus";
    static final String SECTION = "utilities";
    public static final String ENABLED_KEY = SECTION + ".enabled", SAVED_HOTBARS_KEY = SECTION + ".savedHotbars",
        SEARCH_FOCUS_KEY = SECTION + ".searchFocus";
    public static final boolean DEFAULT_ENABLED = true, DEFAULT_SAVED_HOTBARS = true, DEFAULT_SEARCH_FOCUS = true;
    private Utilities() {}
    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    public static boolean savedHotbarsEnabled() { return UnifiedConfig.bool(SAVED_HOTBARS_KEY, DEFAULT_SAVED_HOTBARS); }
    public static boolean searchFocusEnabled() { return UnifiedConfig.bool(SEARCH_FOCUS_KEY, DEFAULT_SEARCH_FOCUS); }
    /** 分類全体と機能の両方が有効なときだけ、クリエイティブ画面にタブを追加します。 */
    public static boolean savedHotbarsActive() { return enabled() && savedHotbarsEnabled(); }
    /** 分類全体と機能の両方が有効なときだけ、検索欄をクリックするまで文字を入力しないようにします。 */
    public static boolean searchFocusActive() { return enabled() && searchFocusEnabled(); }
    public static void setEnabled(boolean value) { save(value, savedHotbarsEnabled(), searchFocusEnabled()); }
    public static void setSavedHotbars(boolean value) { save(enabled(), value, searchFocusEnabled()); }
    public static void setSearchFocus(boolean value) { save(enabled(), savedHotbarsEnabled(), value); }
    private static void save(boolean enabled, boolean savedHotbars, boolean searchFocus) {
        // 同じ分類に保存する道具の詳細設定(計算機など)を消さないように、今の値へ上書きします。
        Properties values = new Properties(), current = UnifiedConfig.snapshot();
        for (String key : current.stringPropertyNames()) if (key.startsWith(SECTION + ".")) values.setProperty(key, current.getProperty(key));
        values.setProperty(ENABLED_KEY, Boolean.toString(enabled));
        values.setProperty(SAVED_HOTBARS_KEY, Boolean.toString(savedHotbars));
        values.setProperty(SEARCH_FOCUS_KEY, Boolean.toString(searchFocus));
        UnifiedConfig.save(SECTION, values);
    }
}
