package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.camera.CameraConfig;
import jp.yellowmqo.clientfeatures.camera.CameraPresetScreen;
import jp.yellowmqo.clientfeatures.camera.CameraProfiles;
import jp.yellowmqo.clientfeatures.camera.PlayerVisibility;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CameraSettingsSessionTest {
    private static final String FOLLOW = "camera.navigation.followPlayer";
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private FeatureScreen root;
    @Before public void setup() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file);
        jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.load();
        jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load(); jp.yellowmqo.clientfeatures.skin.SkinSettings.load();
        jp.yellowmqo.clientfeatures.title.TitleSettings.load(); CameraConfig.save(CameraConfig.snapshot());
        root = new FeatureScreen(null); SettingsSession.begin(root);
    }
    @After public void cleanup() throws Exception { if (UnifiedConfig.editing()) SettingsSession.cancelChanges(); }
    private CameraPresetScreen modifiedPage() throws Exception {
        CameraPresetScreen page = new CameraPresetScreen(root); CameraProfiles profiles = CameraConfig.snapshot();
        profiles.current.playerVisibility = PlayerVisibility.SELF_ONLY;
        profiles.create("保持した撮影設定", profiles.current);
        profiles.info.scale = 130; profiles.info.visible[0] = false; profiles.info.panelOnLeft = true;
        Properties draft = profiles.properties();
        draft.setProperty(FOLLOW, "vehicleView");
        Map<String, Object> changes = new LinkedHashMap<String, Object>();
        for (int control : new int[] {20, 22, 25}) changes.put(CameraPresetScreen.class.getName() + ":" + control + ":0", draft);
        ((SettingsScreen) page).writeDraftValues(changes);
        SettingsSession.retain(page); return page;
    }
    @Test public void pendingWarningReturnsToTheRetainedCameraEditorAndGlobalSavePersistsIt() throws Exception {
        CameraPresetScreen page = modifiedPage(); assertEquals(3, SettingsSession.pendingCount(root));
        for (PendingChange change : SettingsSession.pendingChanges(root)) {
            assertSame(page, change.destination(root));
            assertEquals(change.route, SettingsNavigation.selection(page));
        }
        assertEquals(1, CameraConfig.snapshot().presets.size());
        assertEquals("false", CameraConfig.snapshot().properties().getProperty(FOLLOW));
        SettingsSession.applyChanges(root); UnifiedConfig.initialize(file);
        assertEquals(2, CameraConfig.snapshot().presets.size()); assertTrue(CameraConfig.snapshot().info.panelOnLeft); assertFalse(UnifiedConfig.editing());
        assertEquals(PlayerVisibility.SELF_ONLY, CameraConfig.snapshot().current.playerVisibility);
        assertEquals("vehicleView", CameraConfig.snapshot().properties().getProperty(FOLLOW));
        assertTrue(CameraConfig.snapshot().info.panelOnLeft); assertEquals(130, CameraConfig.snapshot().info.scale); assertFalse(CameraConfig.snapshot().info.visible[0]);
    }
    @Test public void resetInfoRestoresDefaultDisplayWhileKeepingThePanelSideAndPresets() throws Exception {
        CameraPresetScreen screen = modifiedPage();
        screen.selectSection(CameraPresetScreen.sectionForControl(22));
        assertTrue(screen.canResetSetting(SettingsScreen.ALL_SETTINGS));
        java.lang.reflect.Method reset = CameraPresetScreen.class.getDeclaredMethod("resetDraft", int.class);
        reset.setAccessible(true); reset.invoke(screen, SettingsScreen.ALL_SETTINGS);
        assertFalse(screen.canResetSetting(SettingsScreen.ALL_SETTINGS));
        assertEquals(2, SettingsSession.pendingCount(root));
        SettingsSession.applyChanges(root);
        assertTrue(CameraConfig.snapshot().info.panelOnLeft);
        assertEquals(100, CameraConfig.snapshot().info.scale);
        assertTrue(CameraConfig.snapshot().info.visible[0]);
        assertEquals(2, CameraConfig.snapshot().presets.size());
    }
    @Test public void resettingPanelValuesKeepsSavedPositionsAndOtherEdits() throws Exception {
        CameraPresetScreen page = modifiedPage();
        CameraProfiles profiles = CameraConfig.snapshot();
        profiles.positions.add(new jp.yellowmqo.clientfeatures.camera.CameraPositions.Position("地点", "local:test", 0, 1, 2, 3, 4, 5));
        Map<String, Object> edits = new LinkedHashMap<String, Object>();
        edits.put(CameraPresetScreen.class.getName() + ":23:0", profiles.properties());
        ((SettingsScreen) page).writeDraftValues(edits);
        page.selectSection(4);
        assertTrue(page.canResetSetting(25));
        java.lang.reflect.Method reset = CameraPresetScreen.class.getDeclaredMethod("resetDraft", int.class);
        reset.setAccessible(true);
        reset.invoke(page, 25);
        assertFalse(page.canResetSetting(25));
        SettingsSession.completePage(page);
        CameraProfiles saved = CameraConfig.snapshot();
        assertFalse(saved.info.panelOnLeft);
        assertEquals(PlayerVisibility.OTHERS_ONLY, saved.current.playerVisibility);
        assertEquals("false", saved.properties().getProperty(FOLLOW));
        assertEquals(130, saved.info.scale);
        assertEquals(2, saved.presets.size());
        assertEquals("地点", saved.positions.entries.get(0).name);
    }

    // 「その他」タブの「すべて既定値へ戻す」は、そのタブにある起動時の画角・超広角・ギャラリーボタン・撮影中のパネル設定をすべて戻し、他のタブは戻しません。
    @Test public void otherTabDefaultsRestoreEverySettingOnTheTab() throws Exception {
        CameraPresetScreen page = modifiedPage();
        Properties changed = new Properties();
        changed.setProperty("camera.startup.resetFov", "true"); changed.setProperty("camera.startup.millimeters", "false");
        changed.setProperty("camera.startup.value", "90.0"); changed.setProperty("camera.experimental.wideLens", "true");
        changed.setProperty("camera.experimental.spout", "true");
        Map<String, Object> edits = new LinkedHashMap<String, Object>();
        edits.put(CameraPresetScreen.class.getName() + ":24:0", changed);
        edits.put(CameraPresetScreen.class.getName() + ":26:0", 1);
        edits.put(CameraPresetScreen.class.getName() + ":32:0", true);
        ((SettingsScreen) page).writeDraftValues(edits);
        page.selectSection(4);
        assertTrue(page.canResetSetting(SettingsScreen.ALL_SETTINGS));
        java.lang.reflect.Method reset = CameraPresetScreen.class.getDeclaredMethod("resetDraft", int.class);
        reset.setAccessible(true);
        reset.invoke(page, SettingsScreen.ALL_SETTINGS);
        assertFalse(page.canResetSetting(SettingsScreen.ALL_SETTINGS));
        for (int control : new int[] {24, 25, 32}) assertFalse("設定" + control + "が戻っていません", page.canResetSetting(control));
        Map<String, Object> values = page.draftValues();
        // 記録に含める設定は「位置記録」タブの設定なので、ここでは戻しません。
        assertEquals(1, values.get(CameraPresetScreen.class.getName() + ":26:0"));
        assertEquals(false, values.get(CameraPresetScreen.class.getName() + ":32:0"));
        Properties startup = (Properties) values.get(CameraPresetScreen.class.getName() + ":24:0");
        assertEquals("false", startup.getProperty("camera.experimental.wideLens"));
        assertEquals("false", startup.getProperty("camera.experimental.spout"));
        assertEquals("false", startup.getProperty("camera.startup.resetFov"));
        // 開いていないタブの変更(情報表示)は残します。
        assertTrue(page.canResetSetting(22));
        page.selectSection(0);
        assertTrue(page.canResetSetting(SettingsScreen.ALL_SETTINGS));
    }

    @Test public void positionScopeWarningOpensPositionsAndCanRestoreTheDefault() throws Exception {
        CameraPresetScreen page = new CameraPresetScreen(root);
        String key = CameraPresetScreen.class.getName() + ":26:0";
        assertTrue(((SettingsScreen) page).writeDraftValues(java.util.Collections.<String, Object>singletonMap(key, 1)));
        SettingsSession.retain(page);
        PendingChange warning = SettingsSession.pendingChanges(root).get(0);
        assertEquals("Camera/positions", warning.route);
        assertSame(page, warning.destination(root));
        assertEquals(1, page.section());
        assertTrue(page.canResetSetting(SettingsScreen.ALL_SETTINGS));

        java.lang.reflect.Method reset = CameraPresetScreen.class.getDeclaredMethod("resetDraft", int.class);
        reset.setAccessible(true);
        reset.invoke(page, SettingsScreen.ALL_SETTINGS);
        assertEquals(jp.yellowmqo.clientfeatures.camera.CameraProfiles.DEFAULT_POSITION_SETTINGS, page.draftValues().get(key));
        assertFalse(page.canResetSetting(SettingsScreen.ALL_SETTINGS));
        assertEquals(0, SettingsSession.pendingCount(root));
    }

    // ギャラリーボタンの設定は「その他」の変更として扱い、保存先の変更・復元とは互いに影響しません。
    @Test public void galleryButtonIsTrackedSeparatelyFromTheDestination() throws Exception {
        CameraPresetScreen page = new CameraPresetScreen(root);
        String name = CameraPresetScreen.class.getName();
        assertTrue(((SettingsScreen) page).writeDraftValues(java.util.Collections.<String, Object>singletonMap(name + ":32:0", true)));
        SettingsSession.retain(page);
        assertEquals(1, SettingsSession.pendingCount(root));
        PendingChange warning = SettingsSession.pendingChanges(root).get(0);
        assertEquals("Camera/other", warning.route);
        assertSame(page, warning.destination(root));
        assertEquals(4, page.section());
        Properties storage = new Properties();
        storage.setProperty("camera.storage.folder", "camera/travel");
        ((SettingsScreen) page).writeDraftValues(java.util.Collections.<String, Object>singletonMap(name + ":33:0",
            jp.yellowmqo.clientfeatures.camera.CameraNotificationClick.GALLERY));
        assertEquals("Camera/other", SettingsSession.pendingChanges(root).get(1).route);
        ((SettingsScreen) page).writeDraftValues(java.util.Collections.<String, Object>singletonMap(name + ":21:0", storage));
        assertEquals(jp.yellowmqo.clientfeatures.camera.CameraNotificationClick.GALLERY, page.draftValues().get(name + ":33:0"));
        assertEquals(true, page.draftValues().get(name + ":32:0"));
        java.lang.reflect.Method reset = CameraPresetScreen.class.getDeclaredMethod("resetDraft", int.class);
        reset.setAccessible(true);
        page.selectSection(3);
        reset.invoke(page, SettingsScreen.ALL_SETTINGS);
        assertEquals(true, page.draftValues().get(name + ":32:0"));
        SettingsSession.completePage(page);
        SettingsSession.applyChanges(root);
        assertTrue(CameraConfig.snapshot().storage.galleryButton);
        assertEquals(jp.yellowmqo.clientfeatures.camera.CameraNotificationClick.GALLERY, CameraConfig.snapshot().storage.notificationClick);
        assertEquals("", CameraConfig.snapshot().storage.folder);
    }

    @Test public void importedRecordsStayPendingOnTheirTabsAndRespectCompletionAndDiscard() throws Exception {
        CameraProfiles incoming = new CameraProfiles();
        incoming.create("読み込んだ撮影設定", incoming.current);
        incoming.positions.add(new jp.yellowmqo.clientfeatures.camera.CameraPositions.Position("読み込んだ地点", "local:test", 0, 1, 2, 3, 4, 5));
        CameraPresetScreen page = new CameraPresetScreen(root);
        importRecords(page, incoming);
        page.selectSection(0);
        SettingsSession.retain(page);
        assertEquals(2, SettingsSession.pendingCount(root));
        for (PendingChange change : SettingsSession.pendingChanges(root)) {
            assertTrue(change.route.equals("Camera/positions") || change.route.equals("Camera/presets"));
            assertSame(page, change.destination(root));
            assertEquals(change.route, SettingsNavigation.selection(page));
        }
        assertTrue(CameraConfig.snapshot().positions.entries.isEmpty());
        assertEquals(1, CameraConfig.snapshot().presets.size());
        SettingsSession.completePage(page);
        assertEquals(0, SettingsSession.pendingCount(root));
        assertEquals(1, CameraConfig.snapshot().positions.entries.size());
        assertEquals(2, CameraConfig.snapshot().presets.size());
        SettingsSession.cancelChanges();
        assertTrue(CameraConfig.snapshot().positions.entries.isEmpty());
        assertEquals(1, CameraConfig.snapshot().presets.size());

        SettingsSession.begin(root);
        CameraPresetScreen saved = new CameraPresetScreen(root);
        importRecords(saved, incoming);
        SettingsSession.retain(saved);
        SettingsSession.applyChanges(root);
        UnifiedConfig.initialize(file);
        assertEquals("読み込んだ地点", CameraConfig.snapshot().positions.entries.get(0).name);
        assertEquals("読み込んだ撮影設定", CameraConfig.snapshot().presets.get(1).name);
    }

    private static void importRecords(CameraPresetScreen page, CameraProfiles incoming) throws Exception {
        String cameraPackage = CameraPresetScreen.class.getPackage().getName();
        Class<?> transfer = Class.forName(cameraPackage + ".CameraRecordTransfer");
        Class<?> kind = Class.forName(cameraPackage + ".CameraRecordTransfer$Kind");
        Class<?> selection = Class.forName(cameraPackage + ".CameraRecordDialogs$Selection");
        java.lang.reflect.Method capture = transfer.getDeclaredMethod("capture", CameraProfiles.class, kind);
        java.lang.reflect.Constructor<?> select = selection.getDeclaredConstructor(transfer, int.class);
        java.lang.reflect.Method apply = CameraPresetScreen.class.getDeclaredMethod("applyImported", selection);
        capture.setAccessible(true);
        select.setAccessible(true);
        apply.setAccessible(true);
        for (Object value : kind.getEnumConstants()) {
            Object records = capture.invoke(null, incoming, value);
            assertEquals(1, apply.invoke(page, select.newInstance(records, -1)));
        }
    }

    @Test public void globalDiscardRestoresEvenConfirmedCameraEditsWithoutWritingTheFile() throws Exception {
        byte[] before = Files.readAllBytes(file.toPath()); CameraPresetScreen page = modifiedPage();
        SettingsSession.completePage(page); assertEquals(0, SettingsSession.pendingCount(root));
        assertEquals(2, CameraConfig.snapshot().presets.size()); assertTrue(CameraConfig.snapshot().info.panelOnLeft);
        assertEquals(PlayerVisibility.SELF_ONLY, CameraConfig.snapshot().current.playerVisibility);
        assertEquals("vehicleView", CameraConfig.snapshot().properties().getProperty(FOLLOW));
        SettingsSession.cancelChanges(); assertEquals(1, CameraConfig.snapshot().presets.size());
        assertEquals(PlayerVisibility.OTHERS_ONLY, CameraConfig.snapshot().current.playerVisibility);
        assertEquals("false", CameraConfig.snapshot().properties().getProperty(FOLLOW));
        assertFalse(CameraConfig.snapshot().info.panelOnLeft); assertEquals(100, CameraConfig.snapshot().info.scale); assertTrue(CameraConfig.snapshot().info.visible[0]);
        assertArrayEquals(before, Files.readAllBytes(file.toPath()));
    }
}
