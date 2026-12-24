package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import jp.yellowmqo.clientfeatures.calculator.CalculatorSettings;
import jp.yellowmqo.clientfeatures.camera.CameraPresetScreen;
import jp.yellowmqo.clientfeatures.core.*;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** 本体設定の画面と、各機能の「自動」の表示・保存・破棄を確かめます。 */
public class GeneralSettingsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final String KEY = GeneralSettingsScreen.class.getName() + ":" + GeneralSettingsScreen.THEME + ":0";
    private FeatureScreen root;
    private Object originalLocale;
    private static Field field(Class<?> type, String name) throws Exception { Field value = type.getDeclaredField(name); value.setAccessible(true); return value; }
    @SuppressWarnings("unchecked") private static List<GuiButton> buttons(GuiScreen screen) throws Exception { return (List<GuiButton>) field(GuiScreen.class, "buttonList").get(screen); }
    private static GuiButton button(GuiScreen screen, int id) throws Exception {
        for (GuiButton button : buttons(screen)) if (button.id == id) return button;
        throw new AssertionError(id);
    }
    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties")); CalculatorSettings.load();
        Field locale = field(net.minecraft.client.resources.I18n.class, "i18nLocale");
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(null); root.width = 427; root.height = 216; SettingsSession.begin(root);
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        field(net.minecraft.client.resources.I18n.class, "i18nLocale").set(null, originalLocale);
    }
    private GeneralSettingsScreen edit(int theme) throws Exception {
        GeneralSettingsScreen screen = (GeneralSettingsScreen) SettingsNavigation.navigate(root, GeneralSettingsScreen.ROUTE);
        assertSame(root, screen.settingsParent());
        screen.writeDraftValues(Collections.<String, Object>singletonMap(KEY, theme));
        SettingsSession.retain(screen);
        return screen;
    }

    @Test public void staysAboveTheFeaturesOnEveryPageWithoutOverlap() throws Exception {
        for (int width : new int[] {320, 427, 640}) for (int height : new int[] {160, 216, 296, 456}) {
            root.width = width; root.height = height; root.revealControl(0);
            for (int page = 0; page < 30; page++) {
                GuiButton general = button(root, FeatureScreen.GENERAL);
                assertEquals("本体設定...", general.displayString); assertEquals(20, general.height);
                assertEquals(SettingsViewport.panelLeft(width), general.xPosition); assertEquals(SettingsViewport.panelRight(width), general.xPosition + general.width);
                for (GuiButton a : buttons(root)) for (GuiButton b : buttons(root)) if (a != b) assertFalse(width + "x" + height + " " + a.displayString + "/" + b.displayString,
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
                for (GuiButton other : buttons(root)) if (other.id >= 0) assertTrue(other.yPosition >= general.yPosition + general.height + 12);
                GuiButton next = null;
                for (GuiButton other : buttons(root)) if (other.id == -3) next = other;
                if (next == null || !next.enabled) break;
                root.actionPerformed(next);
            }
        }
    }

    @Test public void editingShowsOnAutomaticScreensBeforeSavingAndCanBeDiscarded() throws Exception {
        GeneralSettingsScreen general = edit(BaseTheme.LIGHT);
        assertEquals(BaseTheme.DARK, BaseTheme.current());
        List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(1, changes.size()); assertEquals("本体設定 > テーマ", changes.get(0).label);
        assertEquals(FeatureScreen.GENERAL, changes.get(0).overviewControl()); assertSame(general, changes.get(0).destination(root));
        UtilitiesScreen utilities = new UtilitiesScreen(root); utilities.width = 427; utilities.height = 216; utilities.selectSection(UtilitiesScreen.CALCULATOR_SECTION); utilities.initGui();
        XaeroToolsScreen xaero = new XaeroToolsScreen(root); xaero.width = 427; xaero.height = 296; xaero.selectSection(XaeroToolsScreen.RAIL_MAP_SECTION); xaero.initGui();
        StartupSettings startup = new StartupSettings(root); startup.width = 427; startup.height = 216; startup.initGui();
        assertEquals("テーマ: 自動 (ライト)", button(utilities, UtilitiesScreen.THEME).displayString);
        assertEquals("テーマ: 自動 (ライト)", button(xaero, XaeroToolsScreen.THEME).displayString);
        assertEquals("テーマ: 自動 (ライト)", button(startup, StartupSettings.THEME).displayString);
        assertEquals(CalculatorSettings.LIGHT, utilities.theme());
        KeyboardSettingsScreen keyboard = new KeyboardSettingsScreen(root); keyboard.width = 427; keyboard.height = 216; keyboard.initGui();
        assertEquals(KeyboardSettings.LIGHT, keyboard.theme());
        SettingsSession.discardPending(root, changes);
        assertEquals(0, SettingsSession.pendingCount(root)); assertEquals(BaseTheme.DARK, GeneralSettingsScreen.editing());
    }

    @Test public void finishingSavesAndCancellingRestores() throws Exception {
        edit(BaseTheme.MIDNIGHT); SettingsSession.applyChanges(root);
        assertEquals(BaseTheme.MIDNIGHT, BaseTheme.current()); assertEquals(CalculatorSettings.MIDNIGHT, CalculatorSettings.shown());
        SettingsSession.begin(root);
        GeneralSettingsScreen screen = edit(BaseTheme.GRAY); SettingsSession.completePage(screen);
        assertEquals(BaseTheme.GRAY, BaseTheme.current());
        SettingsSession.cancelChanges();
        assertEquals(BaseTheme.MIDNIGHT, BaseTheme.current());
        SettingsSession.begin(root);
        screen = edit(BaseTheme.MIDNIGHT); screen.resetSetting(GeneralSettingsScreen.THEME);
        assertEquals(BaseTheme.DARK, screen.draftValues().get(KEY));
    }

    @Test public void startupThemeSurvivesTogglingAndCancelling() throws Exception {
        StartupSettings startup = (StartupSettings) SettingsNavigation.navigate(root, "DawnCanvas");
        startup.writeDraftValues(Collections.<String, Object>singletonMap(StartupSettings.class.getName() + ":" + StartupSettings.THEME + ":0", BaseTheme.GRAY));
        SettingsSession.completePage(startup);
        assertEquals(BaseTheme.GRAY, Theme.snapshot().theme);
        Feature dawn = FeatureRegistry.all().get(FeatureRegistry.indexOf("DawnCanvas"));
        dawn.setEnabled(true); assertEquals(BaseTheme.GRAY, Theme.snapshot().theme);
        SettingsSession.cancelChanges();
        assertEquals(BaseTheme.AUTO, Theme.snapshot().theme); assertFalse(Theme.snapshot().enabled);
    }

    @Test public void colorsAreOnlyEditableOnTheCustomTheme() throws Exception {
        StartupSettings startup = new StartupSettings(root, true); startup.width = 427; startup.height = 296; startup.initGui();
        assertFalse(button(startup, 10).enabled); assertTrue(button(startup, 10).displayString.contains("1C1C1C")); assertFalse(startup.canResetSetting(10));
        startup.selectSection(2); startup.initGui(); assertFalse(button(startup, StartupSettings.RTM_UPPER).enabled);
        startup.selectSection(0);
        startup.writeDraftValues(Collections.<String, Object>singletonMap(StartupSettings.class.getName() + ":" + StartupSettings.THEME + ":0", BaseTheme.CUSTOM));
        startup.initGui();
        assertTrue(button(startup, 10).enabled); assertTrue(button(startup, 10).displayString.contains("FFFFFF"));
        startup.selectSection(2); startup.initGui(); assertTrue(button(startup, StartupSettings.RTM_UPPER).enabled);
    }

    @Test public void cameraHighlightPickerSharesTheDraftOfItsParent() throws Exception {
        ColorPicker picker = (ColorPicker) SettingsNavigation.navigate(root, CameraPresetScreen.HIGHLIGHT_ROUTE);
        CameraPresetScreen camera = (CameraPresetScreen) picker.settingsParent();
        String key = CameraPresetScreen.class.getName() + ":" + CameraPresetScreen.HIGHLIGHT + ":0";
        field(ColorPicker.class, "color").setInt(picker, 0x123456); SettingsSession.retain(picker);
        assertEquals(0x123456, camera.draftValues().get(key)); assertEquals(1, SettingsSession.pendingCount(root));
        PendingChange change = SettingsSession.pendingChanges(root).get(0);
        assertEquals("Camera > その他 > ハイライトカラー", change.label); assertSame(camera, change.destination(root));
        SettingsSession.completePage(picker);
        assertEquals("123456", UnifiedConfig.snapshot().getProperty("camera.panel.highlight"));
        // 並べた色を選び直すと、色を選ぶ画面に残る編集中の値より優先します。
        picker = camera.highlightSettings(); field(ColorPicker.class, "color").setInt(picker, 0x654321); SettingsSession.retain(picker);
        SettingsSession.discardDraft(CameraPresetScreen.HIGHLIGHT_ROUTE);
        ((SettingsScreen) camera).writeDraftValues(Collections.<String, Object>singletonMap(key, 0x5AA2F5));
        SettingsSession.applyChanges(root);
        assertEquals("5AA2F5", UnifiedConfig.snapshot().getProperty("camera.panel.highlight"));
    }
}
