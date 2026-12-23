package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.core.*;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class XaeroToolsScreenTest {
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
    private XaeroToolsScreen page(String route) throws Exception { return (XaeroToolsScreen) SettingsNavigation.navigate(root, route); }
    private static void toggle(RailModelsScreen page, int id) { page.actionPerformed(new GuiButton(id, 0, 0, "")); }
    private static RailModelsScreen models(XaeroToolsScreen page) {
        RailModelsScreen result = new RailModelsScreen(page); result.width = 427; result.height = 240; result.initGui();
        return result;
    }
    private static void toggle(XaeroToolsScreen page, int id) { page.actionPerformed(new GuiButton(id, 0, 0, "")); }

    @Test public void defaultsKeepOnlyCavesEnabled() {
        assertTrue(XaeroTools.enabled()); assertTrue(XaeroTools.caveLayersEnabled());
        assertFalse(XaeroTools.waypointsEnabled()); assertFalse(XaeroTools.waypointsActive()); assertFalse(XaeroTools.railMapEnabled());
        assertTrue(FeatureRegistry.all().get(FeatureRegistry.indexOf(XaeroTools.TITLE)).hasSettings());
    }
    @Test public void eachTabRetainsItsDraftAndWarningReturnsToTheToggle() throws Exception {
        String[] labels = {"Xaero Tools > Cave Layers > 有効・無効", "Xaero Tools > Japanese Support > 有効・無効", "Xaero Tools > Rail Map > 有効・無効"};
        int[] ids = {XaeroToolsScreen.CAVE_LAYERS, XaeroToolsScreen.WAYPOINTS, XaeroToolsScreen.RAIL_MAP};
        for (int section = 0; section < ids.length; section++) {
            byte[] original = Files.readAllBytes(file.toPath());
            XaeroToolsScreen page = page(XaeroToolsScreen.ROUTES[section]);
            assertEquals(section, page.section()); assertEquals(XaeroToolsScreen.ROUTES[section], SettingsNavigation.selection(page));
            toggle(page, ids[section]);
            SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
            assertEquals(1, SettingsSession.pendingCount(other));
            PendingChange warning = SettingsSession.pendingChanges(other).get(0);
            assertEquals(XaeroToolsScreen.ROUTES[section], warning.route); assertEquals(ids[section], warning.control);
            assertEquals(labels[section], warning.label); assertSame(page, warning.destination(root));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
            SettingsSession.cancelChanges();
            assertTrue(XaeroTools.caveLayersEnabled()); assertFalse(XaeroTools.waypointsEnabled()); assertFalse(XaeroTools.railMapEnabled());
        }
    }
    @Test public void completeDiscardAndDefaultsRestoreTheDraft() throws Exception {
        XaeroToolsScreen page = page(XaeroToolsScreen.WAYPOINTS_ROUTE);
        toggle(page, XaeroToolsScreen.WAYPOINTS); SettingsSession.completePage(page);
        assertTrue(XaeroTools.waypointsActive()); assertTrue(XaeroTools.caveLayersEnabled()); assertEquals(0, SettingsSession.pendingCount(page));
        toggle(page, XaeroToolsScreen.WAYPOINTS); page.restoreSettings(); SettingsSession.discardRetained(page);
        assertTrue(page.waypointsDraft());
        SettingsSession.applyChanges(root); UnifiedConfig.initialize(file); assertTrue(XaeroTools.waypointsEnabled());
        XaeroToolsScreen again = page(XaeroToolsScreen.WAYPOINTS_ROUTE);
        again.resetSetting(SettingsScreen.ALL_SETTINGS); assertFalse(again.waypointsDraft()); assertTrue(again.caveLayersDraft());
    }
    @Test public void railMapChoiceIsSavedAndRestoredToTheDefault() throws Exception {
        XaeroToolsScreen page = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
        toggle(page, XaeroToolsScreen.RAIL_MAP); SettingsSession.completePage(page); SettingsSession.applyChanges(root);
        UnifiedConfig.initialize(file);
        assertTrue(XaeroTools.railMapEnabled()); assertTrue(XaeroTools.caveLayersEnabled()); assertFalse(XaeroTools.waypointsEnabled());
        XaeroToolsScreen again = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
        again.resetSetting(SettingsScreen.ALL_SETTINGS); assertFalse(again.railMapDraft());
    }
    private static void rails(String... models) throws Exception {
        Class<?> line = Class.forName("jp.yellowmqo.clientfeatures.xaerorails.RailLine");
        java.lang.reflect.Constructor<?> constructor = line.getDeclaredConstructor(int.class, int.class, int.class, String[].class, float[][].class); constructor.setAccessible(true);
        java.util.List<Object> lines = new java.util.ArrayList<Object>();
        for (int i = 0; i < models.length; i++) lines.add(constructor.newInstance(i, 64, 0, new String[] {models[i]}, new float[][] {{0, 0, 0, 100 - i, 0, 0}}));
        Field source = jp.yellowmqo.clientfeatures.xaerorails.RailModels.class.getDeclaredField("source"); source.setAccessible(true);
        source.set(null, (java.util.function.Supplier<Object>) () -> models.length == 0 ? null : lines);
    }
    @SuppressWarnings("unchecked") private static java.util.List<GuiButton> buttons(GuiScreen page) throws Exception {
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true); return (java.util.List<GuiButton>) field.get(page);
    }
    @Test public void railMapOptionsAreKeptSavedAndRestored() throws Exception {
        rails("1067mm_PC", "P_R_7");
        try {
            byte[] original = Files.readAllBytes(file.toPath());
            XaeroToolsScreen page = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
            page.initGui();
            int[] ids = {XaeroToolsScreen.THEME, XaeroToolsScreen.RAIL_WIDTH};
            for (int id : ids) for (GuiButton button : new java.util.ArrayList<GuiButton>(buttons(page))) if (button.id == id) {
                cpw.mods.fml.client.config.GuiSlider slider = (cpw.mods.fml.client.config.GuiSlider) button;
                slider.sliderValue = 1; slider.updateSlider(); if (slider.parent != null) slider.parent.onChangeSliderValue(slider);
            }
            toggle(models(page), RailModelsScreen.FIRST_MODEL + 1);
            RailMapOptions draft = page.optionsDraft();
            assertEquals(new RailMapOptions(RailMapOptions.Tone.MIDNIGHT, RailMapOptions.MAX_WIDTH, java.util.Collections.singletonMap("P_R_7", true)), draft);
            // ほかの画面へ移っても編集中の値を保ち、警告から元の設定へ戻れます。
            SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
            java.util.Set<String> labels = new java.util.TreeSet<String>();
            for (PendingChange change : SettingsSession.pendingChanges(other)) { labels.add(change.label); assertEquals(XaeroToolsScreen.RAIL_MAP_ROUTE, change.route); assertSame(page, change.destination(root)); }
            assertEquals(new java.util.TreeSet<String>(java.util.Arrays.asList("Xaero Tools > Rail Map > テーマ", "Xaero Tools > Rail Map > 線の太さ", "Xaero Tools > Rail Map > 線路のモデル")), labels);
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
            SettingsSession.cancelChanges(); assertEquals(RailMapOptions.DEFAULT, XaeroTools.railMapOptions());

            page = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
            page.initGui();
            toggle(models(page), RailModelsScreen.HIDE_ALL); SettingsSession.completePage(page); SettingsSession.applyChanges(root); UnifiedConfig.initialize(file);
            java.util.Map<String, Boolean> hidden = XaeroTools.railMapOptions().models;
            assertEquals(2, hidden.size()); assertFalse(hidden.containsValue(true));
            // 有効・無効だけを変えても、Rail Mapの設定は残ります。
            XaeroTools.setEnabled(false); XaeroTools.setEnabled(true); UnifiedConfig.initialize(file); assertEquals(hidden, XaeroTools.railMapOptions().models);
            page = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
            page.initGui();
            toggle(models(page), RailModelsScreen.AUTOMATIC); assertEquals(RailMapOptions.DEFAULT, page.optionsDraft());
            toggle(models(page), RailModelsScreen.SHOW_ALL); page.resetSetting(SettingsScreen.ALL_SETTINGS); assertEquals(RailMapOptions.DEFAULT, page.optionsDraft());
        } finally { rails(); }
    }
    @Test public void everyModelIsReachedByScrollingOnASmallWindow() throws Exception {
        String[] models = new String[30];
        for (int i = 0; i < models.length; i++) models[i] = "rail" + i;
        rails(models);
        try {
            XaeroToolsScreen page = page(XaeroToolsScreen.RAIL_MAP_ROUTE);
            page.width = 320; page.height = 216; page.initGui();
            for (int id : new int[] {XaeroToolsScreen.THEME, XaeroToolsScreen.RAIL_WIDTH, XaeroToolsScreen.RAIL_MODELS}) {
                page.scrollBy(1000); page.focusSetting(id); page.initGui();
                boolean found = false;
                for (GuiButton button : buttons(page)) if (button.id == id) { found = true; assertTrue("警告から移動した設定 " + id, button.visible && button.yPosition + button.height <= page.areaBottom()); }
                assertTrue(found);
            }
            for (int[] size : new int[][] {{320, 216}, {427, 240}, {960, 540}}) {
                RailModelsScreen list = new RailModelsScreen(page);
                list.width = size[0]; list.height = size[1]; list.initGui();
                java.util.Set<Integer> seen = new java.util.TreeSet<Integer>();
                for (int step = 0; step <= models.length; step++, list.scrollBy(1)) for (GuiButton button : buttons(list)) {
                    assertTrue(button.xPosition >= 0 && button.xPosition + button.width <= size[0] && button.yPosition + button.height <= size[1]);
                    if (button.id >= RailModelsScreen.FIRST_MODEL) { assertTrue(button.yPosition + button.height <= size[1] - 26); seen.add(button.id); }
                }
                assertEquals(models.length, seen.size());
            }
        } finally { rails(); }
    }
    /** 別々だった2つの背景は、地図の背景のほうをテーマとして引き継ぎます。なくした設定は、次に保存したときに消えます。 */
    @Test public void separateBackgroundsBecomeOneTheme() throws Exception {
        Files.write(file.toPath(), "xaerotools.railMap.mapBackground=dark\nxaerotools.railMap.nameBackground=light\nxaerotools.railMap.coveredRails=true\n".getBytes(StandardCharsets.UTF_8));
        UnifiedConfig.initialize(file); assertEquals(RailMapOptions.Tone.DARK, XaeroTools.railMapOptions().theme);
        XaeroTools.setEnabled(true); UnifiedConfig.initialize(file); assertEquals(RailMapOptions.Tone.DARK, XaeroTools.railMapOptions().theme);
        String saved = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertFalse(saved.contains("Background")); assertFalse(saved.contains("coveredRails")); assertTrue(saved.contains("xaerotools.railMap.theme=dark"));
    }
    @Test public void masterTogglePreservesTheIndividualChoices() {
        XaeroTools.setFeatures(false, true, false);
        XaeroTools.setEnabled(false); assertFalse(XaeroTools.waypointsActive());
        XaeroTools.setEnabled(true); assertTrue(XaeroTools.waypointsActive()); assertFalse(XaeroTools.caveLayersEnabled());
    }
    @Test public void oldCaveLayersChoiceIsCarriedOver() throws Exception {
        for (boolean old : new boolean[] {true, false}) {
            Files.write(file.toPath(), ("xaerocaves.enabled=" + old + "\n").getBytes(StandardCharsets.UTF_8));
            UnifiedConfig.initialize(file);
            assertTrue(XaeroTools.enabled()); assertEquals(old, XaeroTools.caveLayersEnabled());
            XaeroTools.setFeatures(old, true, false);
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("xaerocaves."));
            UnifiedConfig.initialize(file); assertEquals(old, XaeroTools.caveLayersEnabled());
        }
    }
}
