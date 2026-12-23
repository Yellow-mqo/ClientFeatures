package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.calculator.CalculatorSettings;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost;
import jp.yellowmqo.clientfeatures.utilities.Utilities;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class UtilitiesScreenTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private FeatureScreen root;
    private Object locale;
    @Before public void initialize() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file); CalculatorSettings.load(); BrightnessBoost.load();
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true);
        locale = field.get(null); field.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 240;
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true); field.set(null, locale);
    }
    private UtilitiesScreen page() throws Exception { return (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.GENERAL_ROUTE); }
    private void toggle(UtilitiesScreen page) { page.actionPerformed(new GuiButton(UtilitiesScreen.SAVED_HOTBARS, 0, 0, "")); }

    @Test public void defaultsAreEnabledAndCategoryNameIsSeparateFromTheFeature() {
        assertTrue(Utilities.enabled()); assertTrue(Utilities.savedHotbarsEnabled()); assertTrue(Utilities.savedHotbarsActive());
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf(Utilities.TITLE));
        assertTrue(feature.hasSettings()); assertTrue(feature.enabled());
        assertNotEquals(Utilities.TITLE, Utilities.SAVED_HOTBARS_TITLE);
        boolean listed = false;
        for (SettingsNavigation.Entry entry : new SettingsNavigation().allEntries())
            if (entry.key.equals(UtilitiesScreen.GENERAL_ROUTE)) { assertEquals("General", entry.label); assertEquals(Utilities.TITLE, entry.parent); listed = true; }
        assertTrue(listed);
    }
    @Test public void navigationRetainsDraftAndWarningReturnsToTheToggle() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        UtilitiesScreen page = page(); toggle(page);
        assertFalse(page.savedHotbarsDraft());
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(Utilities.savedHotbarsEnabled()); assertEquals(1, SettingsSession.pendingCount(other));
        PendingChange warning = SettingsSession.pendingChanges(other).get(0);
        assertEquals(UtilitiesScreen.GENERAL_ROUTE, warning.route); assertEquals(UtilitiesScreen.SAVED_HOTBARS, warning.control);
        assertEquals("Utilities > Saved Hotbars > 有効・無効", warning.label); assertSame(page, warning.destination(root));
        assertSame(page, SettingsNavigation.navigate(other, UtilitiesScreen.GENERAL_ROUTE));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.applyChanges(page); assertFalse(Utilities.savedHotbarsEnabled());
        UnifiedConfig.initialize(file); assertFalse(Utilities.savedHotbarsEnabled()); assertFalse(Utilities.savedHotbarsActive());
    }
    @Test public void completeDiscardAndDefaultsRestoreTheDraft() throws Exception {
        UtilitiesScreen page = page(); toggle(page); SettingsSession.completePage(page);
        assertFalse(Utilities.savedHotbarsEnabled()); assertFalse(page.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(page));
        toggle(page); page.restoreSettings(); SettingsSession.discardRetained(page);
        assertFalse(page.savedHotbarsDraft()); assertFalse(Utilities.savedHotbarsEnabled());
        SettingsSession.applyChanges(root); UnifiedConfig.initialize(file); assertFalse(Utilities.savedHotbarsEnabled());
    }
    @Test public void defaultsRestoreTheToggleAndGlobalDiscardKeepsTheFile() throws Exception {
        Utilities.setSavedHotbars(false); byte[] original = Files.readAllBytes(file.toPath());
        UtilitiesScreen page = page(); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertTrue(page.savedHotbarsDraft()); assertTrue(page.settingStates.dirty());
        SettingsSession.cancelChanges();
        assertFalse(Utilities.savedHotbarsEnabled()); assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void searchFocusKeepsItsOwnDraftAndWarningInGeneral() throws Exception {
        assertTrue(Utilities.searchFocusEnabled());
        UtilitiesScreen page = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.GENERAL_ROUTE);
        assertEquals(UtilitiesScreen.GENERAL_SECTION, page.section());
        assertEquals(UtilitiesScreen.GENERAL_ROUTE, SettingsNavigation.selection(page));
        page.actionPerformed(new GuiButton(UtilitiesScreen.SEARCH_FOCUS, 0, 0, ""));
        assertFalse(page.searchFocusDraft()); assertTrue(page.savedHotbarsDraft());
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertTrue(Utilities.searchFocusEnabled()); assertEquals(1, SettingsSession.pendingCount(other));
        PendingChange warning = SettingsSession.pendingChanges(other).get(0);
        assertEquals(UtilitiesScreen.GENERAL_ROUTE, warning.route); assertEquals(UtilitiesScreen.SEARCH_FOCUS, warning.control);
        assertEquals("Utilities > Search Focus > 有効・無効", warning.label); assertSame(page, warning.destination(root));
        assertEquals(UtilitiesScreen.GENERAL_SECTION, page.section());
        SettingsSession.applyChanges(page);
        assertFalse(Utilities.searchFocusEnabled()); assertTrue(Utilities.savedHotbarsEnabled());
        UnifiedConfig.initialize(file); assertFalse(Utilities.searchFocusEnabled()); assertFalse(Utilities.searchFocusActive());
        // 既定値への復元で有効に戻ります。
        UtilitiesScreen again = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.GENERAL_ROUTE);
        again.resetSetting(SettingsScreen.ALL_SETTINGS); assertTrue(again.searchFocusDraft());
        SettingsSession.cancelChanges(); assertFalse(Utilities.searchFocusEnabled());
    }
    /** 明るさ補正のタブの切り替えと補正方式が、警告・完了・破棄・既定値への復元で独立して働きます。 */
    @Test public void brightnessTabKeepsItsOwnDraftWarningAndDefaults() throws Exception {
        assertEquals(-1, FeatureRegistry.indexOf(BrightnessBoost.TITLE));
        assertFalse(BrightnessBoost.enabled()); assertEquals(BrightnessBoost.Mode.GAMMA, BrightnessBoost.mode());
        byte[] original = Files.readAllBytes(file.toPath());
        UtilitiesScreen page = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.BRIGHTNESS_ROUTE);
        assertEquals(UtilitiesScreen.BRIGHTNESS_SECTION, page.section()); assertEquals(UtilitiesScreen.BRIGHTNESS_ROUTE, SettingsNavigation.selection(page));
        page.actionPerformed(new GuiButton(UtilitiesScreen.BRIGHTNESS, 0, 0, ""));
        page.actionPerformed(new GuiButton(UtilitiesScreen.BRIGHTNESS_MODE, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertFalse(BrightnessBoost.enabled()); assertEquals(2, SettingsSession.pendingCount(other));
        java.util.Set<String> labels = new java.util.TreeSet<String>();
        for (PendingChange warning : SettingsSession.pendingChanges(other)) {
            labels.add(warning.label); assertEquals(UtilitiesScreen.BRIGHTNESS_ROUTE, warning.route); assertSame(page, warning.destination(root));
        }
        assertEquals(new java.util.TreeSet<String>(java.util.Arrays.asList("Utilities > Brightness Boost > 有効・無効", "Utilities > Brightness Boost > 補正方式")), labels);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.completePage(page);
        assertTrue(BrightnessBoost.enabled()); assertTrue(BrightnessBoost.available()); assertEquals(BrightnessBoost.Mode.NIGHT_VISION, BrightnessBoost.mode());
        assertTrue(Utilities.savedHotbarsEnabled()); assertFalse(CalculatorSettings.enabled);
        // 別のタブの「すべて既定値へ戻す」では変わらず、このタブでは2項目とも戻ります。
        page.selectSection(UtilitiesScreen.GENERAL_SECTION); page.resetSetting(SettingsScreen.ALL_SETTINGS); assertTrue(page.brightnessDraft());
        page.selectSection(UtilitiesScreen.BRIGHTNESS_SECTION); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertFalse(page.brightnessDraft()); assertEquals(BrightnessBoost.Mode.GAMMA, page.brightnessModeDraft());
        // 全体の破棄で、完了済みの値も設定を開く前へ戻ります。
        SettingsSession.cancelChanges();
        assertFalse(BrightnessBoost.enabled()); assertEquals(BrightnessBoost.Mode.GAMMA, BrightnessBoost.mode());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    /** Utilities全体を無効にすると明るさ補正も止まり、個別の選択と補正方式は残ります。 */
    @Test public void masterToggleStopsBrightnessBoostAndKeepsItsValues() throws Exception {
        BrightnessBoost.set(true, BrightnessBoost.Mode.NIGHT_VISION);
        Utilities.setEnabled(false); assertFalse(BrightnessBoost.available()); assertTrue(BrightnessBoost.enabled());
        UnifiedConfig.initialize(file); BrightnessBoost.load();
        assertTrue(BrightnessBoost.enabled()); assertEquals(BrightnessBoost.Mode.NIGHT_VISION, BrightnessBoost.mode()); assertFalse(BrightnessBoost.available());
        Utilities.setEnabled(true); assertTrue(BrightnessBoost.available());
    }
    @Test public void calculatorTabKeepsItsOwnDraftWarningAndDefaults() throws Exception {
        assertFalse(CalculatorSettings.enabled);
        byte[] original = Files.readAllBytes(file.toPath());
        UtilitiesScreen page = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.CALCULATOR_ROUTE);
        assertEquals(UtilitiesScreen.CALCULATOR_ROUTE, SettingsNavigation.selection(page));
        page.actionPerformed(new GuiButton(UtilitiesScreen.CALCULATOR, 0, 0, ""));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        assertFalse(CalculatorSettings.enabled); assertEquals(1, SettingsSession.pendingCount(other));
        PendingChange warning = SettingsSession.pendingChanges(other).get(0);
        assertEquals(UtilitiesScreen.CALCULATOR_ROUTE, warning.route); assertEquals("Utilities > Calculator > 有効・無効", warning.label);
        assertSame(page, warning.destination(root)); assertEquals(UtilitiesScreen.CALCULATOR_SECTION, page.section());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.completePage(page); assertTrue(CalculatorSettings.enabled);
        assertTrue(Utilities.savedHotbarsEnabled()); assertTrue(Utilities.searchFocusEnabled());
        // 開いているタブの項目だけを既定値へ戻し、全体の破棄で開く前の値に戻します。
        page.resetSetting(SettingsScreen.ALL_SETTINGS); assertEquals(1, SettingsSession.pendingCount(page));
        SettingsSession.cancelChanges(); assertFalse(CalculatorSettings.enabled);
    }
    @Test public void calculatorRowsFitAboveTheStatusAndDoNotOverlap() throws Exception {
        Field list = GuiScreen.class.getDeclaredField("buttonList"); list.setAccessible(true);
        UtilitiesScreen page = new UtilitiesScreen(root);
        for (int width : new int[] {320, 321, 427, 640, 853}) for (int height : new int[] {216, 240, 296}) {
            page.width = width; page.height = height; page.selectSection(UtilitiesScreen.CALCULATOR_SECTION); page.initGui();
            java.util.List<GuiButton> all = new java.util.ArrayList<GuiButton>();
            for (Object value : (java.util.List<?>) list.get(page)) all.add((GuiButton) value);
            for (int id : new int[] {UtilitiesScreen.CALCULATOR, UtilitiesScreen.NUMPAD, UtilitiesScreen.THEME, UtilitiesScreen.POSITION,
                UtilitiesScreen.colorId(page.theme(), 0), UtilitiesScreen.colorId(page.theme(), 1)}) {
                GuiButton row = all.stream().filter(button -> button.id == id).findFirst().get();
                assertTrue("「未保存」の表示に重なります: " + id + ", 高さ" + height, row.yPosition + row.height <= height - 63);
            }
            for (GuiButton a : all) for (GuiButton b : all) if (a != b) assertFalse("操作が重なっています: " + a.id + ", " + b.id,
                a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
        }
    }
    @Test public void savingUtilitiesKeepsTheCalculatorAndTheMasterToggleStopsIt() throws Exception {
        CalculatorSettings.enabled = true; CalculatorSettings.left = 120; CalculatorSettings.save();
        assertTrue(CalculatorSettings.active());
        Utilities.setSavedHotbars(false); Utilities.setEnabled(false);
        assertFalse(CalculatorSettings.active());
        UnifiedConfig.initialize(file); CalculatorSettings.load();
        assertTrue(CalculatorSettings.enabled); assertEquals(120, CalculatorSettings.left); assertFalse(Utilities.savedHotbarsEnabled());
        Utilities.setEnabled(true); assertTrue(CalculatorSettings.active());
        assertFalse(Utilities.savedHotbarsEnabled());
    }
    @Test public void masterTogglePreservesTheIndividualChoice() throws Exception {
        Utilities.setSavedHotbars(false);
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf(Utilities.TITLE));
        feature.setEnabled(false); assertFalse(Utilities.enabled()); feature.setEnabled(true);
        assertFalse(Utilities.savedHotbarsEnabled()); assertFalse(Utilities.savedHotbarsActive());
        Utilities.setSavedHotbars(true); assertTrue(Utilities.savedHotbarsActive());
        Utilities.setEnabled(false); assertFalse(Utilities.savedHotbarsActive());
    }
}
