package jp.yellowmqo.clientfeatures.xaerowaypoints;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class WaypointTranslationsTest {
    private static final String KEY = "gui.xaero_waypoints_global";

    @Test public void onlyMissingJapaneseIsAddedAndDisablingRestoresTheOriginal() {
        Map<String, String> table = new HashMap<String, String>();
        table.put(KEY, "Global");
        WaypointTranslations translations = new WaypointTranslations(Collections.singletonMap(KEY, "グローバル"));
        translations.update(true, table);
        assertEquals("グローバル", table.get(KEY));
        translations.update(false, table);
        assertEquals("Global", table.get(KEY));

        // リソースパックなどの日本語訳は書き換えず、MODにない項目は増やしません。
        table.put(KEY, "全体");
        translations.update(true, table);
        assertEquals("全体", table.get(KEY));
        translations.update(false, table);
        assertEquals("全体", table.get(KEY));
        table.clear();
        translations.update(true, table);
        assertTrue(table.isEmpty());
    }

    /** 意味がずれた訳は、Xaeroの元の訳と同じときだけ直し、無効にすると戻します。 */
    @Test public void wrongJapaneseIsCorrectedOnlyWhenItIsTheOriginal() {
        String key = "gui.xaero_opacity";
        WaypointTranslations translations = new WaypointTranslations(Collections.singletonMap(key + "<透明度", "不透明度"));
        for (String[] each : new String[][] {{"透明度", "不透明度"}, {"濃さ", "濃さ"}}) {
            Map<String, String> table = new HashMap<String, String>(Collections.singletonMap(key, each[0]));
            translations.update(true, table);
            assertEquals(Collections.singletonMap(key, each[1]), table);
            translations.update(false, table);
            assertEquals(Collections.singletonMap(key, each[0]), table);
        }
    }
    /** CLIENTFEATURES_XAERO_MODSに実物のMODのフォルダーを指定すると、使われている項目がすべて日本語になることを確かめます。 */
    @Test public void everyTextUsedByXaeroIsJapanese() throws Exception {
        String folder = System.getenv("CLIENTFEATURES_XAERO_MODS");
        org.junit.Assume.assumeTrue(folder != null);
        Map<String, String> english = new HashMap<String, String>(), table = new HashMap<String, String>();
        StringBuilder classes = new StringBuilder();
        for (String name : new String[] {"Xaeros_Minimap_21.10.44_Forge_1.7.10.jar", "XaerosWorldMap_1.14.1.33_Forge_1.7.10.jar"}) {
            java.io.File file = new java.io.File(folder, name);
            org.junit.Assume.assumeTrue(file.isFile());
            try (java.util.zip.ZipFile jar = new java.util.zip.ZipFile(file)) {
                Map<String, String> japanese = new HashMap<String, String>();
                for (java.util.zip.ZipEntry entry : Collections.list(jar.entries())) {
                    boolean en = entry.getName().endsWith("/lang/en_US.lang"), ja = entry.getName().endsWith("/lang/ja_JP.lang");
                    if (!en && !ja && !entry.getName().endsWith(".class")) continue;
                    byte[] bytes;
                    try (java.io.InputStream input = jar.getInputStream(entry)) { bytes = com.google.common.io.ByteStreams.toByteArray(input); }
                    if (!en && !ja) { classes.append(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1)); continue; }
                    for (String line : new String(bytes, java.nio.charset.StandardCharsets.UTF_8).split("\\r?\\n")) {
                        int at = line.indexOf('=');
                        if (at > 0 && line.charAt(0) != '#') (en ? english : japanese).put(line.substring(0, at), line.substring(at + 1));
                    }
                }
                for (Map.Entry<String, String> entry : english.entrySet()) if (!table.containsKey(entry.getKey())) table.put(entry.getKey(), entry.getValue());
                table.putAll(japanese);
            }
        }
        Map<String, String> before = new HashMap<String, String>(table);
        WaypointTranslations.load().update(true, table);
        java.util.Set<String> plain = new java.util.HashSet<String>(java.util.Arrays.asList("OK", "ON", "OFF", "N", "E", "S", "W", "Minecraft", "24h", "12h"));
        java.util.List<String> left = new java.util.ArrayList<String>();
        for (Map.Entry<String, String> entry : table.entrySet())
            if (classes.indexOf(entry.getKey()) >= 0 && !WaypointTranslations.hasJapanese(entry.getValue()) && !plain.contains(entry.getValue())) left.add(entry.getKey() + "=" + entry.getValue());
        assertEquals("英語のままの項目", Collections.emptyList(), left);
        for (Map.Entry<String, String> entry : WaypointTranslations.read().entrySet()) {
            String key = entry.getKey().split("<")[0];
            assertEquals("今の版のXaeroで使われる訳です: " + key, entry.getValue(), table.get(key));
            assertEquals("差し込む値の数 " + key, placeholders(before.get(key)), placeholders(entry.getValue()));
            // Xaeroの説明文は、半角スペースの位置だけで折り返します。幅は200までです。
            if (key.contains("_box")) for (String word : entry.getValue().split(" ")) assertTrue(key + ": " + word, word.length() <= 22);
        }
    }
    private static java.util.List<String> placeholders(String text) {
        java.util.List<String> result = new java.util.ArrayList<String>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("%(?:\\d\\$)?[sd]").matcher(text);
        while (matcher.find()) result.add(matcher.group());
        Collections.sort(result);
        return result;
    }
    static class Screen { String screenTitle = WorldMapSettingsTexts.TITLE; }
    static final class Child extends Screen {}
    @Test public void worldMapSettingsTitleAndButtonAreTranslated() throws Exception {
        net.minecraft.client.gui.GuiButton button = new net.minecraft.client.gui.GuiButton(1, 0, 0, WorldMapSettingsTexts.MINIMAP), other = new net.minecraft.client.gui.GuiButton(2, 0, 0, "Other");
        Child screen = new Child();
        WorldMapSettingsTexts.translate(screen, java.util.Arrays.asList(button, other));
        assertEquals("全画面地図の設定", screen.screenTitle);
        assertEquals("ミニマップの設定", button.displayString); assertEquals("Other", other.displayString);
    }

    @Test public void reloadedLanguageIsTranslatedAgain() {
        WaypointTranslations translations = new WaypointTranslations(Collections.singletonMap(KEY, "グローバル"));
        Map<String, String> first = new HashMap<String, String>(Collections.singletonMap(KEY, "Global"));
        translations.update(true, first);
        Map<String, String> reloaded = new HashMap<String, String>(Collections.singletonMap(KEY, "Global"));
        translations.forget();
        translations.update(true, reloaded);
        assertEquals("グローバル", reloaded.get(KEY));
    }

    @Test public void bundledTranslationsAreJapaneseAndCanBeFormatted() throws Exception {
        Map<String, String> texts = WaypointTranslations.read();
        assertTrue(texts.size() > 80);
        for (Map.Entry<String, String> entry : texts.entrySet()) {
            assertTrue(entry.getKey(), entry.getKey().startsWith("gui.xaero_"));
            assertTrue(entry.getKey(), WaypointTranslations.hasJapanese(entry.getValue()));
            if (entry.getValue().contains("%d")) String.format(entry.getValue(), 1); else String.format(entry.getValue(), "a", "b", "c", "d", "e");
        }
        // Xaeroの説明文は「\n」という2文字の語を改行として扱います。
        assertTrue(texts.get("gui.xaero_box_controls").contains(" \\n "));
    }
}
