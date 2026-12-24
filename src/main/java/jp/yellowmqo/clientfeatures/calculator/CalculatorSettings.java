package jp.yellowmqo.clientfeatures.calculator;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import jp.yellowmqo.clientfeatures.utilities.Utilities;

/** チャット中に表示する計算機の設定です。Utilitiesの道具の1つとして、分類全体と計算機の両方が有効なときに働きます。 */
public final class CalculatorSettings {
    public static final String TITLE = "Calculator";
    /** 以前のChat Layoutの値は、設定ファイルの読み込み時にUnifiedConfigがこの分類へ移します。 */
    static final String SECTION = "utilities.calculator";
    public static final boolean DEFAULT_ENABLED = false, DEFAULT_NUMPAD = true;
    public static boolean enabled = DEFAULT_ENABLED;
    /** テンキーで操作するかどうかです。 */
    public static boolean numpad = DEFAULT_NUMPAD;
    /** テーマの番号は色の配列の並びで、設定のスライダーでは自動の後に明るい順(THEME_ORDER)に並べます。自動は本体設定のテーマに合わせます。 */
    public static final int DARK = 0, LIGHT = 1, GRAY = 2, MIDNIGHT = 3, THEMES = 4, AUTO = -1, DEFAULT_THEME = AUTO;
    public static final String[] THEME_NAMES = {"ダーク", "ライト", "グレー", "ミッドナイト"};
    /** 設定ファイルに書くテーマの名前です。 */
    private static final String[] THEME_KEYS = {"dark", "light", "gray", "midnight"};
    /** スライダーの左から右への並び(明るい順)です。 */
    public static final int[] THEME_ORDER = {LIGHT, GRAY, DARK, MIDNIGHT};
    /** 四則演算と「=」のキーの色です(RGB)。テーマごとに記憶します。 */
    public static final int[] DEFAULT_OPERATOR_COLORS = {0x5D6B82, 0xC9D5EA, 0x6C7C96, 0x3F4A5C},
        DEFAULT_EQUALS_COLORS = {0x5F8A62, 0xBFE0C4, 0x6E9A71, 0x3F5E42};
    /** 選んでいるテーマです。自動のこともあるため、色を引くときはshown()を使います。 */
    public static int theme = DEFAULT_THEME;
    /** 位置です。右端・上下中央からの移動量で、左へ0-1000 px、上へ-500-500 px(負の値は下へ)です。 */
    public static final int DEFAULT_LEFT = 0, DEFAULT_UP = 0, MAX_LEFT = 1000, MAX_UP = 500;
    public static int left = DEFAULT_LEFT, up = DEFAULT_UP;
    public static final int[] operatorColors = DEFAULT_OPERATOR_COLORS.clone(), equalsColors = DEFAULT_EQUALS_COLORS.clone();

    private CalculatorSettings() {}

    /** Utilities全体と計算機の両方が有効なときだけ表示します。 */
    public static boolean active() { return enabled && Utilities.enabled(); }
    /** 実際に使うテーマです。 */
    public static int shown() { return theme == AUTO ? THEME_ORDER[BaseTheme.current()] : theme; }
    /** 選んでいるテーマの四則演算のキーの色です。 */
    public static int operatorColor() { return operatorColors[shown()]; }
    /** 選んでいるテーマの「=」のキーの色です。 */
    public static int equalsColor() { return equalsColors[shown()]; }

    public static void load() {
        Properties properties = UnifiedConfig.snapshot();
        enabled = UnifiedConfig.bool(SECTION + ".enabled", DEFAULT_ENABLED);
        numpad = UnifiedConfig.bool(SECTION + ".numpad", DEFAULT_NUMPAD);
        left = UnifiedConfig.integer(SECTION + ".left", DEFAULT_LEFT, 0, MAX_LEFT);
        up = UnifiedConfig.integer(SECTION + ".up", DEFAULT_UP, -MAX_UP, MAX_UP);
        theme = DEFAULT_THEME;
        for (int each = 0; each < THEMES; each++) {
            if (THEME_KEYS[each].equals(properties.getProperty(SECTION + ".theme"))) theme = each;
            operatorColors[each] = color(properties.getProperty(colorKey(each, "Operator")), DEFAULT_OPERATOR_COLORS[each]);
            equalsColors[each] = color(properties.getProperty(colorKey(each, "Equals")), DEFAULT_EQUALS_COLORS[each]);
        }
        save();
    }

    static String colorKey(int theme, String part) { return SECTION + "." + THEME_KEYS[theme] + part + "Color"; }

    private static int color(String value, int fallback) {
        if (value == null) return fallback;
        try { return Theme.parseColor(value); }
        catch (RuntimeException exception) { return fallback; }
    }

    public static void save() {
        Properties properties = new Properties();
        properties.setProperty(SECTION + ".enabled", Boolean.toString(enabled));
        properties.setProperty(SECTION + ".numpad", Boolean.toString(numpad));
        properties.setProperty(SECTION + ".left", Integer.toString(left));
        properties.setProperty(SECTION + ".up", Integer.toString(up));
        properties.setProperty(SECTION + ".theme", theme == AUTO ? BaseTheme.key(BaseTheme.AUTO) : THEME_KEYS[theme]);
        for (int each = 0; each < THEMES; each++) {
            properties.setProperty(colorKey(each, "Operator"), "0x" + Theme.hex(operatorColors[each]));
            properties.setProperty(colorKey(each, "Equals"), "0x" + Theme.hex(equalsColors[each]));
        }
        UnifiedConfig.save(SECTION, properties);
    }
}
