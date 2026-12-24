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
    private static void toggle(XaeroToolsScreen page, int id) { page.actionPerformed(new GuiButton(id, 0, 0, "")); }

    @Test public void defaultsKeepOnlyCavesEnabled() {
        assertTrue(XaeroTools.enabled()); assertTrue(XaeroTools.caveLayersEnabled());
        assertFalse(XaeroTools.waypointsEnabled()); assertFalse(XaeroTools.waypointsActive());
        assertTrue(FeatureRegistry.all().get(FeatureRegistry.indexOf(XaeroTools.TITLE)).hasSettings());
    }
    @Test public void eachTabRetainsItsDraftAndWarningReturnsToTheToggle() throws Exception {
        String[] labels = {"Xaero Tools > Cave Layers > 有効・無効", "Xaero Tools > Japanese Support > 有効・無効"};
        int[] ids = {XaeroToolsScreen.CAVE_LAYERS, XaeroToolsScreen.WAYPOINTS};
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
            assertTrue(XaeroTools.caveLayersEnabled()); assertFalse(XaeroTools.waypointsEnabled());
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
    @Test public void masterTogglePreservesTheIndividualChoices() {
        XaeroTools.setFeatures(false, true);
        XaeroTools.setEnabled(false); assertFalse(XaeroTools.waypointsActive());
        XaeroTools.setEnabled(true); assertTrue(XaeroTools.waypointsActive()); assertFalse(XaeroTools.caveLayersEnabled());
    }
    @Test public void oldCaveLayersChoiceIsCarriedOver() throws Exception {
        for (boolean old : new boolean[] {true, false}) {
            Files.write(file.toPath(), ("xaerocaves.enabled=" + old + "\n").getBytes(StandardCharsets.UTF_8));
            UnifiedConfig.initialize(file);
            assertTrue(XaeroTools.enabled()); assertEquals(old, XaeroTools.caveLayersEnabled());
            XaeroTools.setFeatures(old, true);
            assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("xaerocaves."));
            UnifiedConfig.initialize(file); assertEquals(old, XaeroTools.caveLayersEnabled());
        }
    }
}
