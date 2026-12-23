package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.Locale;

/**
 * ゲームが使っている翻訳の表へ、日本語訳がない項目を足します。無効にしたら元の値に戻します。
 * 「項目<元の訳」と書いた訳は、今の値が元の訳と同じときだけ使います。
 */
final class WaypointTranslations {
    private static final String FILE = "/assets/clientfeatures/xaero/waypoints_ja.txt";
    /** 項目と、置き換える元の訳の区切りです。 */
    static final char REPLACED = '<';
    private final Map<String, String> japanese;
    private final Map<String, String> originals = new HashMap<String, String>();
    private boolean applied;

    WaypointTranslations(Map<String, String> japanese) { this.japanese = japanese; }

    static WaypointTranslations load() throws IOException { return new WaypointTranslations(read()); }

    // 「\n」をそのままXaeroへ渡すため、エスケープを解釈するPropertiesは使いません。
    static Map<String, String> read() throws IOException {
        Map<String, String> result = new LinkedHashMap<String, String>();
        InputStream input = WaypointTranslations.class.getResourceAsStream(FILE);
        if (input == null) throw new FileNotFoundException(FILE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int separator = line.indexOf('=');
                if (line.startsWith("#") || separator <= 0) continue;
                result.put(line.substring(0, separator), line.substring(separator + 1));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /** 言語の読み直しで表が作り直されたため、足した記録を捨てます。 */
    void forget() {
        applied = false;
        originals.clear();
    }

    void update(boolean active) {
        if (active != applied) update(active, currentTable());
    }

    void update(boolean active, Map<String, String> table) {
        if (active == applied) return;
        applied = active;
        if (active) {
            for (Map.Entry<String, String> entry : japanese.entrySet()) {
                int mark = entry.getKey().indexOf(REPLACED);
                String key = mark < 0 ? entry.getKey() : entry.getKey().substring(0, mark), original = table.get(key);
                // Xaero本体やリソースパックの日本語訳があれば、そちらを優先します。意味がずれたXaeroの訳だけは直します。
                if (original == null || (mark < 0 ? hasJapanese(original) : !original.equals(entry.getKey().substring(mark + 1)))) continue;
                originals.put(key, original);
                table.put(key, entry.getValue());
            }
        } else {
            table.putAll(originals);
            originals.clear();
        }
    }

    static boolean hasJapanese(String text) {
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= '\u3000') return true;
        return false;
    }

    @SuppressWarnings("unchecked") private static Map<String, String> currentTable() {
        Locale locale = ReflectionHelper.getPrivateValue(I18n.class, null, "i18nLocale", "field_135054_a");
        return (Map<String, String>) ReflectionHelper.getPrivateValue(Locale.class, locale, "field_135032_a");
    }
}
