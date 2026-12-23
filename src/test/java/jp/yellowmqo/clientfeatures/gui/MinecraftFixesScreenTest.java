package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.*;
import jp.yellowmqo.clientfeatures.capes.CapeSettings;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.fixes.MinecraftFixes;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class MinecraftFixesScreenTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private FeatureScreen root;
    private Object locale;
    @Before public void initialize() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file);
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true);
        locale = field.get(null); field.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 240;
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true); field.set(null, locale);
    }
    private MinecraftFixesScreen page() throws Exception { return (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.GENERAL_ROUTE); }
    private void toggle(MinecraftFixesScreen page) { page.actionPerformed(new GuiButton(MinecraftFixesScreen.SKIN, 0, 0, "")); }
    @Test public void navigationRetainsDraftAndWarningReturnsToExactSetting() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        MinecraftFixesScreen page = page(); toggle(page);
        page.selectSection(0);
        assertEquals(0, page.section());
        assertEquals(Boolean.FALSE, page.draftValues().values().iterator().next());
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(MinecraftFixes.skinEnabled()); assertEquals(1, SettingsSession.pendingCount(other));
        PendingChange warning = SettingsSession.pendingChanges(other).get(0);
        assertEquals(MinecraftFixesScreen.GENERAL_ROUTE, warning.route); assertEquals(MinecraftFixesScreen.SKIN, warning.control);
        assertTrue(warning.label.contains("Skin Fetching")); assertSame(page, warning.destination(root));
        assertSame(page, SettingsNavigation.navigate(other, MinecraftFixesScreen.GENERAL_ROUTE));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.applyChanges(page); assertFalse(MinecraftFixes.skinEnabled());
        UnifiedConfig.initialize(file); assertFalse(MinecraftFixes.skinEnabled());
    }
    @Test public void completeAndDiscardRestoreTheCorrectDraftValues() throws Exception {
        MinecraftFixesScreen page = page(); toggle(page); SettingsSession.completePage(page);
        assertFalse(MinecraftFixes.skinEnabled()); assertFalse(page.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(page));
        toggle(page); page.restoreSettings(); SettingsSession.discardRetained(page);
        assertEquals(Boolean.FALSE, page.draftValues().values().iterator().next()); assertFalse(MinecraftFixes.skinEnabled());
        SettingsSession.applyChanges(root); UnifiedConfig.initialize(file); assertFalse(MinecraftFixes.skinEnabled());
    }
    @Test public void defaultsAndGlobalDiscardPreserveMasterAndSavedFile() throws Exception {
        MinecraftFixes.setSkinEnabled(false); byte[] original = Files.readAllBytes(file.toPath());
        MinecraftFixesScreen page = page(); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(Boolean.TRUE, page.draftValues().values().iterator().next()); assertTrue(page.settingStates.dirty());
        MinecraftFixes.setEnabled(false); assertFalse(MinecraftFixes.skinActive());
        SettingsSession.cancelChanges();
        assertTrue(MinecraftFixes.enabled()); assertFalse(MinecraftFixes.skinEnabled());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void masterTogglePreservesIndividualChoiceAndFeatureNamesStaySeparate() throws Exception {
        Feature feature = null;
        for (Feature candidate : FeatureRegistry.all()) if (candidate.title().equals(MinecraftFixes.TITLE)) feature = candidate;
        assertNotNull(feature); assertTrue(feature.hasSettings()); assertTrue(feature.enabled());
        MinecraftFixes.setSkinEnabled(false); feature.setEnabled(false); feature.setEnabled(true);
        assertFalse(MinecraftFixes.skinEnabled()); assertFalse(MinecraftFixes.skinActive());
    }
    @Test public void loginTogglesRetainDraftAndWarningsSelectTheGeneralTab() throws Exception {
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.GENERAL_ROUTE);
        assertEquals(0, page.section());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.SESSION, 0, 0, ""));
        assertSame(page, SettingsNavigation.navigate(page, MinecraftFixesScreen.GENERAL_ROUTE));
        assertEquals(0, page.section());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.RETRY, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(MinecraftFixes.sessionEnabled()); assertTrue(MinecraftFixes.retryEnabled());
        assertEquals(2, SettingsSession.pendingCount(other));
        for (PendingChange warning : SettingsSession.pendingChanges(other)) {
            assertSame(page, warning.destination(root));
            assertEquals(0, page.section());
            assertEquals(warning.route, SettingsNavigation.selection(page));
        }
        SettingsSession.completePage(page);
        assertFalse(MinecraftFixes.sessionEnabled()); assertFalse(MinecraftFixes.retryEnabled());
        assertEquals(0, SettingsSession.pendingCount(page));
        SettingsSession.applyChanges(page); UnifiedConfig.initialize(file);
        assertFalse(MinecraftFixes.sessionEnabled()); assertFalse(MinecraftFixes.retryEnabled());
    }
    @Test public void capesTabRetainsDraftWarnsAndRestoresDefault() throws Exception {
        assertTrue(MinecraftFixes.capesActive());
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.CAPES_ROUTE);
        assertEquals(MinecraftFixesScreen.CAPES_SECTION, page.section());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.CAPES, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(MinecraftFixes.capesEnabled()); assertEquals(1, SettingsSession.pendingCount(other));
        PendingChange warning = SettingsSession.pendingChanges(other).get(0);
        assertEquals(MinecraftFixesScreen.CAPES_ROUTE, warning.route);
        assertEquals("Minecraft Fixes > Cape Fix > 有効・無効", warning.label);
        assertSame(page, warning.destination(root)); assertEquals(MinecraftFixesScreen.CAPES_SECTION, page.section());
        SettingsSession.completePage(page);
        assertFalse(MinecraftFixes.capesEnabled()); assertTrue(MinecraftFixes.skinEnabled()); assertTrue(MinecraftFixes.sessionEnabled());
        page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(Boolean.TRUE, page.draftValues().get(MinecraftFixesScreen.class.getName() + ":13:0"));
        page.restoreSettings(); assertFalse(page.settingStates.dirty());
        SettingsSession.applyChanges(page); UnifiedConfig.initialize(file); assertFalse(MinecraftFixes.capesEnabled());
        MinecraftFixes.setCapesEnabled(true); MinecraftFixes.setEnabled(false);
        assertFalse(MinecraftFixes.capesActive()); assertTrue(MinecraftFixes.capesEnabled());
        for (SettingsNavigation.Entry entry : new SettingsNavigation().allEntries())
            if (entry.key.equals(MinecraftFixesScreen.CAPES_ROUTE)) assertEquals("Cape Fix", entry.label);
    }
    /** 描画用のフォントなしで、スライダーの値を変えます。 */
    private static void slide(MinecraftFixesScreen page, int id, int value) throws Exception {
        page.width = 427; page.height = 240;
        Field font = GuiScreen.class.getDeclaredField("fontRendererObj"); font.setAccessible(true); font.set(page, TabAlignmentTest.FONT);
        page.selectSection(MinecraftFixesScreen.CAPES_SECTION); page.initGui();
        Field list = GuiScreen.class.getDeclaredField("buttonList"); list.setAccessible(true);
        for (Object each : (List<?>) list.get(page)) if (each instanceof SettingsSlider && ((SettingsSlider) each).id == id) {
            SettingsSlider slider = (SettingsSlider) each;
            slider.setValue(value); slider.parent.onChangeSliderValue(slider);
            return;
        }
        fail("スライダーがありません: " + id);
    }
    @Test public void capeSlidersKeepDraftsWarnAndSave() throws Exception {
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.CAPES_ROUTE);
        assertEquals(CapeSettings.defaults(), page.capeDraft());
        slide(page, MinecraftFixesScreen.CAPE_SEGMENTS, 5); slide(page, MinecraftFixesScreen.CAPE_GRAVITY, 60); slide(page, MinecraftFixesScreen.CAPE_WIND, 35);
        CapeSettings draft = page.capeDraft();
        assertEquals(new CapeSettings(true, 5, 60, 35), draft);
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertEquals(CapeSettings.defaults(), CapeSettings.current());
        Set<String> labels = new TreeSet<String>();
        for (PendingChange warning : SettingsSession.pendingChanges(other)) {
            assertEquals(MinecraftFixesScreen.CAPES_ROUTE, warning.route); labels.add(warning.label);
            assertSame(page, warning.destination(root));
        }
        assertEquals(new TreeSet<String>(Arrays.asList("Minecraft Fixes > Cape Fix > 上下の分割数", "Minecraft Fixes > Cape Fix > 重力", "Minecraft Fixes > Cape Fix > 風")), labels);
        SettingsSession.completePage(page); assertEquals(draft, CapeSettings.current());
        SettingsSession.applyChanges(page); UnifiedConfig.initialize(file); assertEquals(draft, CapeSettings.current());
        // 他の個別機能を保存しても、マントの設定は保持されます。
        MinecraftFixes.setSkinEnabled(false); assertEquals(draft, CapeSettings.current());
    }
    @Test public void capeControlsAreDisabledWhileUnusedAndRestoreDefaults() throws Exception {
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.CAPES_ROUTE);
        int[] sliders = {MinecraftFixesScreen.CAPE_SEGMENTS, MinecraftFixesScreen.CAPE_GRAVITY, MinecraftFixesScreen.CAPE_WIND};
        slide(page, MinecraftFixesScreen.CAPE_WIND, 40);
        for (int id : sliders) assertTrue(page.capeControlEnabled(id));
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.CAPE_SWAY, 0, 0, ""));
        assertEquals("Minecraft Fixes > Cape Fix > 揺れ", PendingChange.of(MinecraftFixesScreen.class.getName() + ":" + MinecraftFixesScreen.CAPE_SWAY + ":0").label);
        assertTrue(page.capeControlEnabled(MinecraftFixesScreen.CAPE_SWAY));
        for (int id : sliders) assertFalse(page.capeControlEnabled(id));
        // 操作できない間も値は保持します。
        assertEquals(new CapeSettings(false, 16, 100, 40), page.capeDraft());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.CAPES, 0, 0, ""));
        assertFalse(page.capeControlEnabled(MinecraftFixesScreen.CAPE_SWAY));
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.CAPE_SWAY, 0, 0, "")); assertFalse(page.capeDraft().sway);
        page.resetSetting(SettingsScreen.ALL_SETTINGS); assertEquals(CapeSettings.defaults(), page.capeDraft());
        page.restoreSettings(); SettingsSession.discardRetained(page);
    }
    /** 作り直す前の設定からは、有効・無効、揺れの有無、風の有無だけを引き継ぎ、残りの古い項目は次の保存で消します。 */
    @Test public void oldCapeSettingsAreMigrated() throws Exception {
        File old = temporary.newFile("old.properties");
        Files.write(old.toPath(), ("minecraftfixes.waveyCapes=false\nminecraftfixes.capeMovement=RIGID\nminecraftfixes.capeWind=WAVES\n"
            + "minecraftfixes.capeGravity=25\nminecraftfixes.capeStyle=BLOCKY\n").getBytes("UTF-8"));
        UnifiedConfig.initialize(old);
        assertFalse(MinecraftFixes.capesEnabled()); assertEquals(new CapeSettings(false, 16, 100, 50), CapeSettings.current());
        MinecraftFixes.setCapesEnabled(true);
        String saved = new String(Files.readAllBytes(old.toPath()), "UTF-8");
        for (String key : new String[] {"waveyCapes", "capeMovement", "capeWind=", "capeGravity=", "capeStyle"}) assertFalse(key, saved.contains(key));
        Files.write(old.toPath(), "minecraftfixes.capeMovement=RIGID\nminecraftfixes.capeSway=true\n".getBytes("UTF-8"));
        UnifiedConfig.initialize(old); assertTrue(CapeSettings.current().sway);
        UnifiedConfig.initialize(file);
    }
    @Test public void loginDefaultsRestoreAndGlobalDiscardKeepSavedChoices() throws Exception {
        MinecraftFixes.setLoginEnabled(false, false); byte[] original = Files.readAllBytes(file.toPath());
        // 「すべて既定値へ戻す」は開いているタブの項目だけを戻します。Cape Fixのタブでは、Generalの項目は変わりません。
        MinecraftFixesScreen page = page(); page.selectSection(MinecraftFixesScreen.CAPES_SECTION); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(Boolean.FALSE, page.draftValues().get(MinecraftFixesScreen.class.getName() + ":11:0"));
        page.selectSection(MinecraftFixesScreen.GENERAL_SECTION); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(Boolean.TRUE, page.draftValues().get(MinecraftFixesScreen.class.getName() + ":11:0"));
        assertEquals(Boolean.TRUE, page.draftValues().get(MinecraftFixesScreen.class.getName() + ":12:0"));
        page.restoreSettings();
        assertFalse(page.settingStates.dirty());
        page.resetSetting(SettingsScreen.ALL_SETTINGS); SettingsSession.completePage(page);
        assertTrue(MinecraftFixes.sessionEnabled()); assertTrue(MinecraftFixes.retryEnabled());
        MinecraftFixes.setEnabled(false); assertFalse(MinecraftFixes.sessionActive()); assertFalse(MinecraftFixes.retryActive());
        SettingsSession.cancelChanges();
        assertFalse(MinecraftFixes.sessionEnabled()); assertFalse(MinecraftFixes.retryEnabled());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    /** Sound Channelsは既定で無効です。有効・無効は未保存の変更として保持され、完了・破棄・既定値への復元に従います。 */
    @Test public void soundChannelsTabRetainsDraftWarnsAndRestoresDefaults() throws Exception {
        assertFalse(jp.yellowmqo.clientfeatures.fixes.SoundChannels.enabled());
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.GENERAL_ROUTE);
        assertEquals(MinecraftFixesScreen.GENERAL_SECTION, page.section());
        assertFalse(page.soundDraft());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.SOUND, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertFalse(jp.yellowmqo.clientfeatures.fixes.SoundChannels.enabled()); assertEquals(1, SettingsSession.pendingCount(other));
        for (PendingChange warning : SettingsSession.pendingChanges(other)) {
            assertEquals(MinecraftFixesScreen.GENERAL_ROUTE, warning.route);
            assertEquals("Minecraft Fixes > Sound Channels > 有効・無効", warning.label);
            assertSame(page, warning.destination(root)); assertEquals(MinecraftFixesScreen.GENERAL_SECTION, page.section());
            assertEquals(warning.route, SettingsNavigation.selection(page));
        }
        SettingsSession.completePage(page);
        assertTrue(jp.yellowmqo.clientfeatures.fixes.SoundChannels.enabled());
        // 他のタブの設定を保存しても、音声の設定は保持されます。
        MinecraftFixes.setSkinEnabled(false); MinecraftFixes.setCapeSettings(jp.yellowmqo.clientfeatures.capes.CapeSettings.defaults());
        assertTrue(jp.yellowmqo.clientfeatures.fixes.SoundChannels.enabled());
        page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertFalse(page.soundDraft());
        page.restoreSettings(); assertFalse(page.settingStates.dirty());
        SettingsSession.applyChanges(page); UnifiedConfig.initialize(file);
        assertTrue(jp.yellowmqo.clientfeatures.fixes.SoundChannels.enabled());
    }
    /** Centered Crosshairは既定で有効です。有効・無効は未保存の変更として保持され、完了・破棄・既定値への復元に従います。 */
    @Test public void centeredCrosshairTabRetainsDraftWarnsAndRestoresDefaults() throws Exception {
        assertTrue(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.enabled());
        MinecraftFixesScreen page = (MinecraftFixesScreen) SettingsNavigation.navigate(root, MinecraftFixesScreen.GENERAL_ROUTE);
        assertEquals(MinecraftFixesScreen.GENERAL_SECTION, page.section());
        assertTrue(page.crosshairDraft());
        page.actionPerformed(new GuiButton(MinecraftFixesScreen.CROSSHAIR, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.enabled()); assertEquals(1, SettingsSession.pendingCount(other));
        for (PendingChange warning : SettingsSession.pendingChanges(other)) {
            assertEquals(MinecraftFixesScreen.GENERAL_ROUTE, warning.route);
            assertEquals("Minecraft Fixes > Centered Crosshair > 有効・無効", warning.label);
            assertSame(page, warning.destination(root)); assertEquals(MinecraftFixesScreen.GENERAL_SECTION, page.section());
            assertEquals(warning.route, SettingsNavigation.selection(page));
        }
        SettingsSession.completePage(page);
        assertFalse(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.enabled());
        assertFalse(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.active());
        // 他のタブの設定を保存しても、クロスヘアの設定は保持されます。
        MinecraftFixes.setSkinEnabled(false); MinecraftFixes.setSoundChannels(true);
        MinecraftFixes.setCapeSettings(jp.yellowmqo.clientfeatures.capes.CapeSettings.defaults());
        assertFalse(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.enabled());
        page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertTrue(page.crosshairDraft());
        page.restoreSettings(); assertFalse(page.settingStates.dirty());
        SettingsSession.applyChanges(page); UnifiedConfig.initialize(file);
        assertFalse(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.enabled());
        // Minecraft Fixes全体を無効にすると、個別の設定にかかわらず働きません。
        MinecraftFixes.setCenteredCrosshair(true); assertTrue(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.active());
        MinecraftFixes.setEnabled(false); assertFalse(jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair.active());
    }
    /** 説明には、検出した環境と上限を「環境 - 上限」で示します。 */
    @Test public void soundDescriptionShowsTheEnvironmentAndItsLimit() throws Exception {
        MinecraftFixes.setSoundChannels(true);
        MinecraftFixesScreen page = page();
        assertFalse(page.settingStates.dirty());
        assertEquals("LWJGL 2 - 256", MinecraftFixesScreen.soundStatus());
        assertTrue(MinecraftFixesScreen.description(MinecraftFixesScreen.SOUND).contains("LWJGL 2 - 256"));
        assertEquals(256, jp.yellowmqo.clientfeatures.fixes.SoundChannels.effectiveCount());
    }
    /** 有効・無効だけの機能はGeneralに名前順で並び、それぞれに説明があります。ツリーの項目はタブと同じ2つです。 */
    @Test public void generalTabListsEveryToggleOnlyFeature() {
        List<String> names = new ArrayList<String>();
        for (int id : MinecraftFixesScreen.TOGGLES) {
            names.add(MinecraftFixesScreen.title(id)); assertFalse(MinecraftFixesScreen.description(id).isEmpty());
        }
        assertEquals(Arrays.asList("Authentication Retry", "Centered Crosshair", "Session Recovery", "Skin Fetching", "Sound Channels"), names);
        List<String> entries = new ArrayList<String>();
        for (SettingsNavigation.Entry entry : new SettingsNavigation().allEntries()) if (entry.parent.equals(MinecraftFixes.TITLE)) entries.add(entry.label);
        assertEquals(Arrays.asList("General", "Cape Fix"), entries);
    }
}
