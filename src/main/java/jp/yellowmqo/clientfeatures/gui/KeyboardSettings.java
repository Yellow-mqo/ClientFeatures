package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import java.util.Locale;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.resources.I18n;

/**
 * Keyboardの配列と配色の設定です。
 * 配色は計算機と同じくテーマで決め、「割り当て済み」と「重複」の2色だけをテーマごとに個別に記憶します。
 */
final class KeyboardSettings {
    static final String TITLE = "Keyboard";
    static final String LANG = "clientfeatures.keyboard.";
    static final String SECTION = "keyboard";

    /** 描画に使う色の役割です。ASSIGNEDとCONFLICTは設定から、それ以外はテーマから取ります。 */
    enum Tone {
        ASSIGNED("assigned"), FREE("free"), CONFLICT("conflict"), HOVER("hover"),
        BACKGROUND("background"), TEXT("text"), OTHER("otherBackground"), TOOLTIP("tooltipBackground");

        final String id;

        Tone(String id) { this.id = id; }
        String label() { return I18n.format(LANG + id); }
    }

    /** 個別に設定できる色です。番号は設定画面の色ボタンの並び(0: 割り当て済み、1: 重複)です。 */
    static final Tone[] CUSTOM = {Tone.ASSIGNED, Tone.CONFLICT};
    static final String[] CUSTOM_LABELS = {"割り当て済みの色", "重複の色"};

    /** テーマの番号です。BaseThemeと同じ番号で、設定のスライダーでは自動の右に明るい順に並べます。 */
    static final int LIGHT = 0, GRAY = 1, DARK = 2, MIDNIGHT = 3, THEMES = 4, AUTO = BaseTheme.AUTO, DEFAULT_THEME = AUTO;
    static final String[] THEME_NAMES = {"ライト", "グレー", "ダーク", "ミッドナイト"};
    /** 設定ファイルに書くテーマの名前です。 */
    static final String[] THEME_KEYS = {"light", "gray", "dark", "midnight"};

    /**
     * テーマから決まる色(RGB)です。並びは未使用・ホバー枠・背景・文字・その他のキー欄・ツールチップ背景です。
     * ホバー中のボタンは背景色で文字や線を描くため、ホバー枠は背景と見分けやすい色にします。
     * ホバー枠以外は青みのない無彩色のグレーにします。
     */
    static final int HOVER_TONE = 1;
    static final int[][] THEME_TONES = {
        {0xC8C8C8, 0x9A6A00, 0xE8E8E8, 0x222222, 0xF5F5F5, 0xFCFCFC},
        {0x555555, 0xF2CC6B, 0x2E2E2E, 0xF0F0F0, 0x3C3C3C, 0x202020},
        {0x3A3A3A, 0xF0C75E, 0x1C1C1C, 0xE8E8E8, 0x282828, 0x111111},
        {0x2A2A2A, 0xD6B95A, 0x0C0C0C, 0xD0D0D0, 0x171717, 0x060606}};
    /** 「割り当て済み」と「重複」の既定値(RGB)です。ライトは暗い文字が読めるよう淡い色にします。 */
    static final int[] DEFAULT_ASSIGNED = {0x8FCCA6, 0x367456, 0x2E6E50, 0x245640},
        DEFAULT_CONFLICT = {0xEE9A9A, 0xA84A53, 0x943C46, 0x76303A};
    /** ライトは明るい面に暗い文字を置くため、ツールチップの文字に影を付けません。 */
    private static final boolean[] TEXT_SHADOW = {false, true, true, true};

    boolean enabled;
    boolean english;
    int theme = DEFAULT_THEME;
    /** 自動のときに使うテーマです。設定画面では、編集中の本体設定のテーマに置き換えます。 */
    int base = BaseTheme.current();
    final int[] assigned = DEFAULT_ASSIGNED.clone(), conflict = DEFAULT_CONFLICT.clone();

    KeyboardSettings(Properties properties) {
        enabled = Boolean.parseBoolean(properties.getProperty("keyboard.enabled", "false"));
        english = "us".equals(properties.getProperty("keyboard.layout"));
        String savedTheme = properties.getProperty("keyboard.theme", "");
        for (int each = 0; each < THEMES; each++) {
            if (THEME_KEYS[each].equals(savedTheme)) theme = each;
            assigned[each] = color(properties.getProperty(colorKey(each, Tone.ASSIGNED)), DEFAULT_ASSIGNED[each]);
            conflict[each] = color(properties.getProperty(colorKey(each, Tone.CONFLICT)), DEFAULT_CONFLICT[each]);
        }
    }

    static KeyboardSettings current() { return new KeyboardSettings(UnifiedConfig.snapshot()); }

    private static String colorKey(int theme, Tone tone) { return "keyboard.color." + THEME_KEYS[theme] + "." + tone.id; }
    private static int color(String value, int fallback) {
        return value != null && value.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(value, 16) : fallback;
    }

    /** 個別に設定できる色の配列です。0は割り当て済み、1は重複です。 */
    int[] custom(int index) { return index == 0 ? assigned : conflict; }
    static int[] customDefaults(int index) { return index == 0 ? DEFAULT_ASSIGNED : DEFAULT_CONFLICT; }

    /** 指定したテーマでの色(RGB)です。 */
    int rgb(int theme, Tone tone) {
        switch (tone) {
            case ASSIGNED: return assigned[theme];
            case CONFLICT: return conflict[theme];
            case FREE: return THEME_TONES[theme][0];
            case HOVER: return THEME_TONES[theme][1];
            case BACKGROUND: return THEME_TONES[theme][2];
            case TEXT: return THEME_TONES[theme][3];
            case OTHER: return THEME_TONES[theme][4];
            default: return THEME_TONES[theme][5];
        }
    }

    /** 実際に使うテーマです。 */
    int shown() { return theme == AUTO ? base : theme; }
    /** 実際に使うテーマでの不透明な色です。 */
    int color(Tone tone) { return 0xFF000000 | rgb(shown(), tone); }
    boolean textShadow() { return TEXT_SHADOW[shown()]; }

    void save() throws IOException {
        Properties values = new Properties();
        values.setProperty("keyboard.enabled", Boolean.toString(enabled));
        values.setProperty("keyboard.layout", english ? "us" : "jis");
        values.setProperty("keyboard.theme", BaseTheme.key(theme));
        for (int each = 0; each < THEMES; each++) {
            values.setProperty(colorKey(each, Tone.ASSIGNED), String.format(Locale.ROOT, "%06X", assigned[each]));
            values.setProperty(colorKey(each, Tone.CONFLICT), String.format(Locale.ROOT, "%06X", conflict[each]));
        }
        UnifiedConfig.update(SECTION, values);
    }
}
