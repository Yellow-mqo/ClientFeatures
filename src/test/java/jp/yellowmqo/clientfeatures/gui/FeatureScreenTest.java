package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.*;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class FeatureScreenTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private FeatureScreen root;
    private Object originalLocale;
    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        jp.yellowmqo.clientfeatures.skin.SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load(); jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.load();
        Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true);
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(null); SettingsSession.begin(root);
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true); locale.set(null, originalLocale);
    }
    @Test public void rootHasColoredFinishAndDiscardButtonsAndNoGlobalActions() throws Exception {
        assertFalse(root.showsGlobalActions()); assertTrue(new StartupSettings(root).showsGlobalActions());
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true);
        for (int width : new int[] {320, 427, 640}) {
            root.width = width; root.height = 216; root.initGui(); root.layoutGlobalActions();
            GuiButton done = null, discard = null;
            for (Object object : (List<?>) field.get(root)) {
                GuiButton button = (GuiButton) object;
                if (button.id == -1) done = button;
                if (button.id == -4) discard = button;
            }
            assertNotNull(done); assertNotNull(discard);
            assertEquals(0x55DD77, done.packedFGColour); assertEquals(0xFF5555, discard.packedFGColour);
            assertEquals(done.yPosition, discard.yPosition); assertEquals(10, discard.xPosition - done.xPosition - done.width);
            assertEquals(SettingsViewport.panelLeft(width), done.xPosition);
            assertEquals(SettingsViewport.panelRight(width), discard.xPosition + discard.width);
        }
    }
    @Test public void warningIsHiddenForZeroAndIncludesTheCountForMultipleChanges() {
        assertEquals("", FeatureScreen.warning(0));
        assertTrue(FeatureScreen.warning(1).contains("未保存"));
        assertTrue(FeatureScreen.warning(2).contains("2件")); assertTrue(FeatureScreen.warning(12).contains("12件"));
    }
    @Test public void keyboardKeepsOriginalLabelsOnOneLineWithSpaceForItsPreview() throws Exception {
        Field buttons = GuiScreen.class.getDeclaredField("buttonList"); buttons.setAccessible(true);
        Field preview = KeyboardSettingsScreen.class.getDeclaredField("previewTop"); preview.setAccessible(true);
        for (int width : new int[] {320, 360, 427, 640}) for (int height : new int[] {216, 296}) {
            KeyboardSettingsScreen keyboard = new KeyboardSettingsScreen(root);
            keyboard.width = width; keyboard.height = height; keyboard.initGui();
            int previewTop = preview.getInt(keyboard);
            assertTrue(height - 66 - previewTop >= 14);
            int colors = 0;
            for (Object entry : (List<?>) buttons.get(keyboard)) {
                GuiButton button = (GuiButton) entry;
                if (!(button instanceof ColorButton)) continue;
                int index = KeyboardSettingsScreen.colorIndexOf(button.id);
                assertEquals(keyboard.theme(), KeyboardSettingsScreen.themeOfColor(button.id));
                String name = KeyboardSettings.CUSTOM_LABELS[index];
                assertTrue(button.width - 24 >= 9 * name.length() + 50);
                assertTrue(button.xPosition >= 0 && button.xPosition + button.width <= width);
                assertTrue(button.yPosition + button.height < previewTop);
                colors++;
            }
            // 個別に設定できるのは選んでいるテーマの「割り当て済み」と「重複」の2色だけです。
            assertEquals(KeyboardSettings.CUSTOM.length, colors);
        }
    }
    @Test public void titleParentToggleKeepsRetainedChildDraftsAndCanBeDiscardedIndependently() throws Exception {
        jp.yellowmqo.clientfeatures.title.TitleSettingsScreen title = new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(root);
        SettingsSession.retain(title);
        String skinKey = title.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.SKIN_ENABLED + ":0";
        ((SettingsScreen) title).writeDraftValues(java.util.Collections.<String, Object>singletonMap(skinKey, false));
        root.width = 427; root.height = 216; root.initGui();
        root.actionPerformed(new GuiButton(FeatureRegistry.indexOf("TitleCanvas") * 2, 0, 0, "有効・無効"));
        assertTrue(FeatureRegistry.all().get(FeatureRegistry.indexOf("TitleCanvas")).enabled());
        assertTrue(jp.yellowmqo.clientfeatures.skin.SkinSettings.enabled); assertTrue(jp.yellowmqo.clientfeatures.title.TitleSettings.enabled);
        assertEquals(false, title.draftValues().get(skinKey)); assertEquals(2, SettingsSession.pendingCount(root));
        assertTrue(root.displayedChanges().isEmpty());
        SettingsSession.discardPending(root, java.util.Collections.singletonList(PendingChange.of("enabled:TitleCanvas")));
        assertFalse(FeatureRegistry.all().get(FeatureRegistry.indexOf("TitleCanvas")).enabled()); assertEquals(false, title.draftValues().get(skinKey));
        assertEquals(1, SettingsSession.pendingCount(root));
        SettingsSession.applyChanges(root);
        assertFalse(FeatureRegistry.all().get(FeatureRegistry.indexOf("TitleCanvas")).enabled());
        assertFalse(jp.yellowmqo.clientfeatures.skin.SkinSettings.enabled); assertTrue(jp.yellowmqo.clientfeatures.title.TitleSettings.enabled);
    }
    @Test public void overviewMarksTheChangedEnabledOrDetailControlIncludingNestedEditors() {
        int dawn = FeatureRegistry.indexOf("DawnCanvas"), mini = FeatureRegistry.indexOf(MiniF3Screen.TITLE);
        int rtm = FeatureRegistry.indexOf(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.TITLE), title = FeatureRegistry.indexOf("TitleCanvas");
        assertEquals(dawn * 2, PendingChange.of("enabled:DawnCanvas").overviewControl());
        assertEquals(dawn * 2 + 1, PendingChange.of(StartupSettings.class.getName() + ":10:0").overviewControl());
        assertEquals(dawn * 2 + 1, PendingChange.of(StartupSettings.class.getName() + ":3:0").overviewControl());
        assertEquals(mini * 2 + 1, PendingChange.of(jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.class.getName() + ":6:0").overviewControl());
        assertEquals(rtm * 2 + 1, PendingChange.of(jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.class.getName() + ":0:0").overviewControl());
        assertEquals(title * 2, PendingChange.of(jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.class.getName() + ":20:0").overviewControl());
        assertEquals(title * 2, PendingChange.of(jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.class.getName() + ":25:0").overviewControl());
        assertEquals(title * 2 + 1, PendingChange.of(jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.class.getName() + ":24:0").overviewControl());
        assertEquals(title * 2 + 1, PendingChange.of(jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.class.getName() + ":9:0").overviewControl());
    }
    @Test public void pendingCountIncludesRuntimeChangesAndDoesNotDoubleCountMirroredColorDrafts() throws Exception {
        assertEquals(0, SettingsSession.pendingCount(root));
        StartupSettings startup = new StartupSettings(root); ColorPicker picker = startup.colorSettings(0, false);
        Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        SettingsSession.retain(picker);
        assertTrue(startup.settingStates.dirty()); assertTrue(picker.settingStates.dirty());
        assertEquals(1, SettingsSession.pendingCount(root));
        ColorPicker other = startup.colorSettings(1, false); color.setInt(other, 0x654321); SettingsSession.retain(other);
        assertEquals(2, SettingsSession.pendingCount(root));
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf("DawnCanvas")); feature.setEnabled(!feature.enabled());
        assertEquals(3, SettingsSession.pendingCount(root));
        feature.setEnabled(!feature.enabled()); assertEquals(2, SettingsSession.pendingCount(root));
        startup.settingStates.restore();
        assertEquals(2, SettingsSession.pendingCount(root));
        color.setInt(picker, Theme.defaults()[0]); SettingsSession.retain(picker);
        color.setInt(other, Theme.defaults()[1]); SettingsSession.retain(other);
        assertEquals(0, SettingsSession.pendingCount(root));
    }
    @Test public void appliedChangesStillCountUntilTheWholeSessionIsSaved() throws Exception {
        StartupSettings startup = new StartupSettings(root); ColorPicker picker = startup.colorSettings(0, false);
        Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        SettingsSession.retain(picker); startup.applyDraft(); startup.settingStates.applied();
        assertFalse(startup.settingStates.dirty()); assertEquals(1, SettingsSession.pendingCount(root));
        SettingsSession.applyChanges(root); assertFalse(UnifiedConfig.editing());
        SettingsSession.begin(root); assertEquals(0, SettingsSession.pendingCount(root));
    }
    @Test public void colorWarningReturnsToTheSameRetainedEditorWithoutApplying() throws Exception {
        StartupSettings startup = new StartupSettings(root); ColorPicker picker = startup.colorSettings(0, false);
        Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        SettingsSession.retain(picker);
        List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(1, changes.size()); assertEquals("DawnCanvas/color/0", changes.get(0).route);
        assertSame(picker, changes.get(0).destination(root));
        assertTrue(startup.settingStates.dirty()); assertTrue(picker.settingStates.dirty());
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0)); assertTrue(UnifiedConfig.editing());
    }
    @Test public void frameChangesRevealTheirSectionOrOpenColorAndKeepBothDrafts() throws Exception {
        jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig frame = new jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig(root, () -> {});
        Field editing = frame.getClass().getDeclaredField("editing"); editing.setAccessible(true);
        Object values = editing.get(frame); Field offsetY = values.getClass().getDeclaredField("offsetY"); offsetY.setAccessible(true);
        int originalY = offsetY.getInt(values); offsetY.setInt(values, originalY + 1);
        ColorPicker picker = frame.colorSettings(false);
        Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        SettingsSession.retain(picker);
        List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(2, changes.size());
        for (PendingChange change : changes) {
            SettingsScreen target = change.destination(root);
            if (change.route.equals("FrameScope/0")) { assertSame(frame, target); assertEquals(0, frame.navigationSection()); }
            else { assertEquals("FrameScope/0/text", change.route); assertSame(picker, target); }
        }
        assertEquals(2, SettingsSession.pendingCount(root)); assertEquals(originalY + 1, offsetY.getInt(values));
        assertEquals(originalY, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.offsetY);
        assertEquals(0x123456, color.getInt(picker)); assertTrue(UnifiedConfig.editing());
    }
    @Test public void enabledWarningReturnsToTheOverviewControl() throws Exception {
        root.width = 320; root.height = 160; root.initGui();
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.TITLE)); feature.setEnabled(!feature.enabled());
        List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(1, changes.size()); assertEquals("overview", changes.get(0).route); assertEquals(FeatureRegistry.indexOf(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.TITLE) * 2, changes.get(0).control);
        assertSame(root, changes.get(0).destination(root)); assertEquals(1, SettingsSession.pendingCount(root));
    }
    @Test public void multipleChangesOnTheSameFrameTabReturnDirectlyWithoutApplying() throws Exception {
        jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig frame = new jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig(root, () -> {});
        Field editing = frame.getClass().getDeclaredField("editing"); editing.setAccessible(true);
        Object values = editing.get(frame);
        for (String name : new String[] {"textShadow", "showBackground"}) {
            Field field = values.getClass().getDeclaredField(name); field.setAccessible(true); field.setBoolean(values, !field.getBoolean(values));
        }
        SettingsSession.retain(frame); frame.selectNavigationSection(2);
        List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(2, changes.size()); PendingChange direct = PendingChange.sharedDestination(changes);
        assertNotNull(direct); assertEquals("FrameScope/0", direct.route);
        assertSame(frame, direct.destination(root)); assertEquals(0, frame.navigationSection());
        assertEquals(2, SettingsSession.pendingCount(root)); assertTrue(UnifiedConfig.editing());
        assertNotEquals(jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textShadow,
            frame.draftValues().get(frame.getClass().getName() + ":4:0"));
    }
    @Test public void differentTabsAndColorEditorsStillRequireAChoice() {
        String frame = jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig.class.getName() + ":";
        assertNull(PendingChange.sharedDestination(java.util.Arrays.asList(PendingChange.of(frame + "4:0"), PendingChange.of(frame + "8:0"))));
        assertNull(PendingChange.sharedDestination(java.util.Arrays.asList(PendingChange.of(frame + "6:0"), PendingChange.of(frame + "7:0"))));
        assertNull(PendingChange.sharedDestination(java.util.Collections.<PendingChange>emptyList()));
        String logo = StartupSettings.class.getName() + ":3:";
        assertEquals("DawnCanvas/logo", PendingChange.sharedDestination(java.util.Arrays.asList(PendingChange.of(logo + "0"), PendingChange.of(logo + "1"))).route);
    }
    @Test public void everyTrackedSettingHasARealNavigationDestination() {
        java.util.List<SettingsScreen> screens = new java.util.ArrayList<SettingsScreen>();
        for (Feature feature : FeatureRegistry.all()) {
            SettingsScreen screen = (SettingsScreen) feature.settings(root);
            if (screen instanceof MiniF3Screen) screens.addAll(java.util.Arrays.asList(((MiniF3Screen) screen).children()));
            else screens.add(screen);
        }
        java.util.Set<String> routes = new java.util.HashSet<String>();
        for (SettingsNavigation.Entry entry : new SettingsNavigation().allEntries()) routes.add(entry.key);
        for (SettingsScreen screen : screens) for (String key : screen.draftValues().keySet()) {
            PendingChange change = PendingChange.of(key);
            assertTrue(key + " -> " + change.route, routes.contains(change.route)); assertFalse(change.label.isEmpty());
        }
    }
}
