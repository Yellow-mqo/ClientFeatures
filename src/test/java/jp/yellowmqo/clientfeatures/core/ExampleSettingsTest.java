package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.capes.CapeSettings;
import jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair;
import jp.yellowmqo.clientfeatures.fixes.MinecraftFixes;
import jp.yellowmqo.clientfeatures.fixes.SoundChannels;
import jp.yellowmqo.clientfeatures.utilities.Utilities;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** 設定例(examples/features.properties)が、今の項目名と初期値に合っていることを確かめます。 */
public class ExampleSettingsTest {
    private static Properties example() throws IOException {
        Properties result = new Properties();
        try (Reader reader = Files.newBufferedReader(new File("examples/features.properties").toPath(), StandardCharsets.UTF_8)) { result.load(reader); }
        return result;
    }

    @Test public void usesNoRenamedOrRemovedKeys() throws Exception { assertEquals(example(), UnifiedConfig.normalize(example())); }

    @Test public void listsTheCurrentKeysWithTheirDefaults() throws Exception {
        Properties defaults = new Properties(), example = example();
        try (Reader reader = new InputStreamReader(ExampleSettingsTest.class.getResourceAsStream("/defaults/features.properties"), StandardCharsets.UTF_8)) { defaults.load(reader); }
        // パノラマの初期値は最新版に追従するため、例では「default」と書きます。
        defaults.setProperty("titlecanvas.background.panorama", "default");
        List<String> wrong = new ArrayList<String>();
        for (String key : defaults.stringPropertyNames()) {
            // 件数で項目が変わる撮影のプリセットと位置は、例に載せません。
            if (key.startsWith("camera.preset") || key.startsWith("camera.position")) continue;
            if (!defaults.getProperty(key).equals(example.getProperty(key))) wrong.add(key + "=" + example.getProperty(key));
        }
        assertEquals(new ArrayList<String>(), wrong);
    }

    /** 期待値の一覧に載せていない、変えるまで書き出さない項目です。 */
    @Test public void matchesTheDefaultsOfKeysWrittenOnlyAfterAChange() throws Exception {
        Properties example = example();
        File empty = File.createTempFile("features", ".properties");
        try {
            UnifiedConfig.initialize(empty);
            check(example, BaseTheme.KEY, BaseTheme.key(BaseTheme.current()));
            check(example, "minecraftfixes.enabled", MinecraftFixes.enabled());
            check(example, "minecraftfixes.authenticationRetry", MinecraftFixes.retryEnabled());
            check(example, "minecraftfixes.capeFix", MinecraftFixes.capesEnabled());
            check(example, "minecraftfixes.sessionRecovery", MinecraftFixes.sessionEnabled());
            check(example, "minecraftfixes.skinFetching", MinecraftFixes.skinEnabled());
            check(example, "minecraftfixes.centeredCrosshair", CenteredCrosshair.enabled());
            check(example, "minecraftfixes.soundChannels", SoundChannels.enabled());
            check(example, CapeSettings.SWAY_KEY, CapeSettings.DEFAULT_SWAY);
            check(example, CapeSettings.SEGMENTS_KEY, CapeSettings.DEFAULT_SEGMENTS);
            check(example, CapeSettings.GRAVITY_KEY, CapeSettings.DEFAULT_GRAVITY);
            check(example, CapeSettings.WIND_KEY, CapeSettings.DEFAULT_WIND);
            check(example, XaeroTools.ENABLED_KEY, XaeroTools.enabled());
            check(example, XaeroTools.CAVE_LAYERS_KEY, XaeroTools.caveLayersEnabled());
            check(example, XaeroTools.WAYPOINTS_KEY, XaeroTools.waypointsEnabled());
            check(example, RailMap.ENABLED_KEY, RailMap.enabled());
            for (RailMap.Target target : RailMap.Target.values()) {
                check(example, target.prefix() + "railWidth", RailMapOptions.DEFAULT_WIDTH);
                check(example, target.prefix() + "minimap", RailMapOptions.DEFAULT_MINIMAP);
                for (RailMapOptions.Item item : RailMapOptions.Item.values()) check(example, target.prefix() + item.key, item.initial);
                check(example, target.prefix() + "theme", BaseTheme.key(RailMapOptions.DEFAULT.choice));
            }
            check(example, Utilities.ENABLED_KEY, Utilities.enabled());
            check(example, Utilities.SAVED_HOTBARS_KEY, Utilities.savedHotbarsEnabled());
            check(example, Utilities.SEARCH_FOCUS_KEY, Utilities.searchFocusEnabled());
        } finally { Files.delete(empty.toPath()); }
    }
    private static void check(Properties example, String key, Object value) { assertEquals(key, String.valueOf(value), example.getProperty(key)); }
}
