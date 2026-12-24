package jp.yellowmqo.clientfeatures.core;

import java.io.IOException;
import java.util.Locale;
import java.util.Properties;

/**
 * 本体設定のテーマと、各機能のテーマに共通の番号・名前です。
 * 各機能のテーマが「自動」のときは、本体設定のテーマに合わせます。起動前にも使うため、Minecraftのクラスには依存しません。
 */
public final class BaseTheme {
    /** テーマの番号です。スライダーの左から右(自動、明るい順の4段階、カスタム)に並べます。カスタムはDawnCanvasだけで使います。 */
    public static final int AUTO = -1, LIGHT = 0, GRAY = 1, DARK = 2, MIDNIGHT = 3, SHADES = 4, CUSTOM = 4;
    public static final int DEFAULT = DARK;
    public static final String SECTION = "general", KEY = SECTION + ".theme";
    private static final String[] NAMES = {"自動", "ライト", "グレー", "ダーク", "ミッドナイト", "カスタム"};
    private static final String[] KEYS = {"auto", "light", "gray", "dark", "midnight", "custom"};
    private static volatile int revision = -1, current = DEFAULT;

    private BaseTheme() {}

    /** 本体設定のテーマ(LIGHT - MIDNIGHT)です。描画のたびに呼ぶため、設定が変わるまで読み取った結果を使い回します。 */
    public static int current() {
        int now = UnifiedConfig.revision();
        if (revision != now) {
            int next = parse(UnifiedConfig.snapshot().getProperty(KEY), DEFAULT);
            current = next < LIGHT || next > MIDNIGHT ? DEFAULT : next;
            revision = now;
        }
        return current;
    }
    /** 自動なら本体設定のテーマへ置き換えます。 */
    public static int resolve(int theme) { return theme == AUTO ? current() : theme; }
    public static void save(int theme) throws IOException {
        Properties values = new Properties();
        values.setProperty(KEY, key(theme));
        UnifiedConfig.update(SECTION, values);
    }

    /** 設定ファイルに書く名前です。 */
    public static String key(int theme) { return KEYS[theme + 1]; }
    /** 画面に出す名前です。 */
    public static String name(int theme) { return NAMES[theme + 1]; }
    /** 自動なら、実際に使うテーマも添えた名前です。 */
    public static String label(int theme, int base) { return theme == AUTO ? name(AUTO) + " (" + name(base) + ")" : name(theme); }
    /** 設定ファイルの名前から番号を求めます。知らない名前ならfallbackです。 */
    public static int parse(String key, int fallback) {
        if (key != null) for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key.trim().toLowerCase(Locale.ROOT))) return i - 1;
        return fallback;
    }
}
