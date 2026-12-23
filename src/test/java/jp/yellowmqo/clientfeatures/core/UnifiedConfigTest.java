package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.LegacySettings;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.chat.ChatLayout;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class UnifiedConfigTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void featureSavesPreserveEveryOtherSectionAndGroupTheFile() throws Exception {
        File file = new File(temporary.getRoot(), "config/clientfeatures/clientfeatures.properties");
        Theme.initialize(file);
        FrameScopeConfig.load(); ChatLayout.load(); RtmToolsSettings.load(); SkinSettings.load();
        int[] colors = Theme.defaults(); colors[0] = 0x17171C;
        Theme.save(true, colors, new Appearance("画像/ロゴ.png", "", Appearance.defaults().memory()));
        FrameScopeConfig.offsetX = 32; FrameScopeConfig.save();
        ChatLayout.offsetUp = 120; ChatLayout.shift = false; ChatLayout.save(); RtmToolsSettings.setEnabled(false);
        RtmToolsSettings.creativeInventory = true; RtmToolsSettings.save();
        SkinSettings.showName = false; SkinSettings.save();
        Theme.initialize(file); FrameScopeConfig.load(); ChatLayout.load(); RtmToolsSettings.load(); SkinSettings.load();
        assertEquals(0x17171C, Theme.snapshot().color(0));
        assertEquals("画像/ロゴ.png", Theme.appearance().logo);
        assertEquals(32, FrameScopeConfig.offsetX);
        assertEquals(120, ChatLayout.offsetUp); assertFalse(RtmToolsSettings.enabled); assertFalse(SkinSettings.showName);
        assertTrue(RtmToolsSettings.creativeInventory); assertFalse(ChatLayout.shift);
        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.indexOf("dawncanvas.background=") < text.indexOf("framescope.display.enabled="));
        assertTrue(text.indexOf("framescope.display.enabled=") < text.indexOf("rtmtools.enabled="));
        assertTrue(text.indexOf("rtmtools.enabled=") < text.indexOf("titlecanvas.skin.enabled="));
        assertTrue(new File(temporary.getRoot(), "config/clientfeatures/dawncanvas").isDirectory());
        assertFalse(new File(temporary.getRoot(), "config/dawncanvas").exists());
    }

    @Test public void importsLegacyForgeValuesOnceWithoutOverwritingNewSettings() throws Exception {
        java.lang.reflect.Field minecraftHome = cpw.mods.fml.relauncher.FMLInjectionData.class.getDeclaredField("minecraftHome");
        minecraftHome.setAccessible(true);
        minecraftHome.set(null, temporary.getRoot());
        Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures/clientfeatures.properties"));
        File oldChat = new File(temporary.getRoot(), "chatshift.cfg");
        Files.write(oldChat.toPath(), "general {\n B:enabled=false\n I:offsetUp=145\n I:inputOffsetUp=20\n B:driverOnly=true\n}\n".getBytes(StandardCharsets.UTF_8));
        LegacySettings.importForge("rtmtools", oldChat, false);
        ChatLayout.load(); RtmToolsSettings.load(); assertFalse(RtmToolsSettings.enabled); assertEquals(145, ChatLayout.offsetUp); assertTrue(ChatLayout.driverOnly);
        assertTrue(ChatLayout.shift); assertFalse(ChatLayout.enabled); assertFalse(RtmToolsSettings.creativeInventory);
        ChatLayout.offsetUp = 55; ChatLayout.save();
        LegacySettings.importForge("rtmtools", oldChat, false);
        ChatLayout.load(); assertEquals(55, ChatLayout.offsetUp);
        File oldFps = new File(temporary.getRoot(), "framescope.cfg");
        Files.write(oldFps.toPath(), "display {\n B:enabled=false\n I:offsetX=24\n S:textColor=123456\n}\nstatistics {\n I:windowSeconds=30\n}\n".getBytes(StandardCharsets.UTF_8));
        LegacySettings.importForge("framescope", oldFps, true); FrameScopeConfig.load();
        assertFalse(FrameScopeConfig.enabled); assertEquals(24, FrameScopeConfig.offsetX);
        assertEquals(0x123456, FrameScopeConfig.textColor); assertEquals(30, FrameScopeConfig.windowSeconds);
    }

    @Test public void removedJapaneseInputSettingsAreDroppedOnSave() throws Exception {
        File file = temporary.newFile("features.properties");
        Files.write(file.toPath(), "japaneseinput.enabled=true\nmapleinput.enabled=true\n".getBytes(StandardCharsets.UTF_8));
        UnifiedConfig.initialize(file);
        assertFalse(UnifiedConfig.hasSection("mapleinput"));
        assertFalse(UnifiedConfig.hasSection("japaneseinput"));
        Properties values = new Properties(); values.setProperty("rtmtools.enabled", "true");
        UnifiedConfig.update("rtmtools", values);
        String saved = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertFalse(saved.contains("mapleinput."));
        assertFalse(saved.contains("japaneseinput."));
    }

    /** 独立した機能だったときの明るさ補正の設定を、Utilitiesの設定として引き継ぎます。新しいキーがあればそちらを優先します。 */
    @Test public void oldBrightnessBoostValuesMoveToUtilities() throws Exception {
        File file = temporary.newFile("features.properties");
        Files.write(file.toPath(), "brightnessboost.enabled=true\nbrightnessboost.mode=NIGHT_VISION\n".getBytes(StandardCharsets.UTF_8));
        // 2回目の起動でも同じ値になり、以前のキーは残りません。
        for (int start = 0; start < 2; start++) {
            UnifiedConfig.initialize(file); jp.yellowmqo.clientfeatures.render.BrightnessBoost.load();
            assertTrue(jp.yellowmqo.clientfeatures.render.BrightnessBoost.enabled());
            assertTrue(jp.yellowmqo.clientfeatures.render.BrightnessBoost.available());
            assertEquals(jp.yellowmqo.clientfeatures.render.BrightnessBoost.Mode.NIGHT_VISION, jp.yellowmqo.clientfeatures.render.BrightnessBoost.mode());
            jp.yellowmqo.clientfeatures.utilities.Utilities.setSearchFocus(false);
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("brightnessboost."));
        }
        Files.write(file.toPath(), "brightnessboost.enabled=true\nutilities.brightnessBoost.enabled=false\n".getBytes(StandardCharsets.UTF_8));
        UnifiedConfig.initialize(file); jp.yellowmqo.clientfeatures.render.BrightnessBoost.load();
        assertFalse(jp.yellowmqo.clientfeatures.render.BrightnessBoost.enabled());
    }

    @Test public void disablingXaeroSkipsTheTransformerAtTheNextStartup() throws Exception {
        File file = temporary.newFile("features.properties");
        UnifiedConfig.initialize(file);
        XaeroTools.captureStartup();
        try {
            assertTrue(XaeroTools.caveLayersAtStartup());
            XaeroTools.setFeatures(false, false, false);
            assertTrue(XaeroTools.caveLayersAtStartup());
            UnifiedConfig.initialize(file);
            XaeroTools.captureStartup();
            assertFalse(XaeroTools.caveLayersAtStartup());
            String map = "xaero.map.gui.GuiMap";
            byte[] original = {1, 2, 3};
            assertSame(original, new XaeroMapTransformer().transform(map, map, original));
            XaeroTools.setFeatures(true, false, false);
            assertFalse(XaeroTools.caveLayersAtStartup());
        } finally {
            XaeroTools.setFeatures(true, false, false);
            XaeroTools.captureStartup();
        }
    }

    @Test public void importingSectionCannotEraseOtherSections() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties"));
        Properties first = new Properties(); first.setProperty("rtmtools.enabled", "false"); UnifiedConfig.update("rtmtools", first);
        Properties invalid = new Properties(); invalid.setProperty("rtmtools.enabled", "true");
        try { UnifiedConfig.update("titlecanvas.skin", invalid); fail(); }
        catch (IllegalArgumentException expected) { /* 分類を越えた更新は保存しません。 */ }
        assertEquals("false", UnifiedConfig.snapshot().getProperty("rtmtools.enabled"));
    }
}
