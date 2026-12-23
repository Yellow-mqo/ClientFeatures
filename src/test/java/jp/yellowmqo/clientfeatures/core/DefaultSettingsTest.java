package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.TreeMap;
import jp.yellowmqo.clientfeatures.camera.CameraConfig;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import jp.yellowmqo.clientfeatures.title.TitleCanvasSettings;
import jp.yellowmqo.clientfeatures.title.TitleSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;

/** 設定ファイルがない状態から各機能を読み込んで保存したとき、初期設定の一覧と同じ値になることを確かめます。 */
public class DefaultSettingsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void emptyConfigMatchesTheExpectedDefaults() throws Exception {
        File file = new File(temporary.getRoot(), "config/clientfeatures/features.properties");
        Theme.initialize(file);
        FrameScopeConfig.load();
        RtmToolsSettings.load(); ChatLayout.load(); jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.load();
        SkinSettings.load(); TitleSettings.load();
        TitleCanvasSettings.setEnabled(TitleCanvasSettings.enabled());
        CameraConfig.save(CameraConfig.snapshot());
        WorldInfoConfig.load(); WorldInfoConfig.setMiniEnabled(WorldInfoConfig.miniEnabled);
        BrightnessBoost.load(); BrightnessBoost.set(BrightnessBoost.enabled(), BrightnessBoost.mode());
        Properties actual = new Properties();
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) { actual.load(reader); }
        Properties expected = new Properties();
        try (Reader reader = new InputStreamReader(DefaultSettingsTest.class.getResourceAsStream("/defaults/features.properties"), StandardCharsets.UTF_8)) {
            expected.load(reader);
        }
        // パノラマの初期値は一覧で最も新しい版に追従するため、一覧から求めます。
        expected.setProperty("titlecanvas.background.panorama", jp.yellowmqo.clientfeatures.title.OfficialPanoramas.latest());
        assertEquals(sorted(expected), sorted(actual));
    }

    private static TreeMap<String, String> sorted(Properties values) {
        TreeMap<String, String> result = new TreeMap<String, String>();
        for (String key : values.stringPropertyNames()) result.put(key, values.getProperty(key));
        return result;
    }
}
