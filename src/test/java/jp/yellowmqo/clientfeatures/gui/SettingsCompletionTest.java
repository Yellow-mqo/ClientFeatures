package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SettingsCompletionTest {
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
    private void set(Object object, String name, Object value) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object, value);
    }
    private void color(ColorPicker picker, int value) throws Exception {
        Field field = ColorPicker.class.getDeclaredField("color"); field.setAccessible(true); field.setInt(picker, value);
    }
    @Test public void completingOneColorOnlyConfirmsThatColorAndLeavesTheOtherDraftPending() throws Exception {
        StartupSettings parent = new StartupSettings(root);
        ColorPicker first = parent.colorSettings(0, false), second = parent.colorSettings(1, false);
        color(first, 0x123456); SettingsSession.retain(first); color(second, 0x654321); SettingsSession.retain(second);
        assertEquals(2, SettingsSession.pendingCount(root)); SettingsSession.completePage(first);
        assertFalse(first.settingStates.dirty()); assertNotEquals(2, parent.settingStates.status(10));
        assertEquals(2, parent.settingStates.status(11)); assertTrue(second.settingStates.dirty());
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals(Theme.defaults()[1], Theme.snapshot().color(1));
        assertEquals(1, SettingsSession.pendingCount(root)); assertEquals("DawnCanvas/color/1", SettingsSession.pendingChanges(root).get(0).route);
        assertNull(SettingsSession.cached("DawnCanvas/color/0"));
        SettingsSession.completePage(parent);
        assertFalse(parent.settingStates.dirty()); assertFalse(second.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(root));
        assertEquals(0x654321, Theme.snapshot().color(1));
        SettingsSession.cancelChanges(); assertArrayEquals(Theme.defaults(), Theme.snapshot().colors());
    }
    @Test public void completedColorSurvivesLeavingTheParentAndSavingFromTheOverview() throws Exception {
        StartupSettings parent = new StartupSettings(root); ColorPicker picker = parent.colorSettings(0, false); color(picker, 0x123456);
        SettingsSession.completePage(picker);
        assertNull(SettingsSession.cached("DawnCanvas")); assertFalse(parent.settingStates.dirty());
        assertEquals(0, SettingsSession.pendingCount(root)); SettingsSession.applyChanges(root);
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals("0x123456", UnifiedConfig.snapshot().getProperty("dawncanvas.background"));
    }

    @Test public void completingThirdForgeColorSavesItIndependentlyOfTheSecond() throws Exception {
        StartupSettings parent = new StartupSettings(root);
        ColorPicker second = parent.colorSettings(5, false);
        ColorPicker third = parent.colorSettings(6, false);
        color(second, 0x123456);
        SettingsSession.retain(second);
        color(third, 0x654321);
        SettingsSession.completePage(third);
        assertEquals(0x654321, Theme.thirdBarColor());
        assertEquals(Theme.defaults()[4], Theme.lowerBarColor());
        assertEquals("DawnCanvas/color/5", SettingsSession.pendingChanges(parent).get(0).route);
        SettingsSession.completePage(parent);
        assertEquals(0x123456, Theme.lowerBarColor());
        assertEquals(0x654321, Theme.thirdBarColor());
    }
    @Test public void completingFrameColorKeepsPositionUnappliedAndRestoringDraftsKeepsTheConfirmedColor() throws Exception {
        GuiFrameScopeConfig frame = new GuiFrameScopeConfig(root, () -> {});
        Field editing = frame.getClass().getDeclaredField("editing"); editing.setAccessible(true); Object values = editing.get(frame);
        Field offset = values.getClass().getDeclaredField("offsetX"); offset.setAccessible(true); offset.setInt(values, 42);
        ColorPicker picker = frame.colorSettings(false); color(picker, 0x123456); SettingsSession.retain(picker);
        SettingsSession.completePage(picker);
        assertNotEquals(2, frame.settingStates.status(6)); assertEquals(2, frame.settingStates.status(2));
        assertEquals(0x123456, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textColor);
        assertEquals(4, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.offsetX);
        assertEquals(1, SettingsSession.pendingCount(root)); frame.settingStates.restore();
        assertEquals(0x123456, frame.draftValues().get(frame.getClass().getName() + ":6:0"));
        assertFalse(frame.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(root));
    }
    @Test public void completedLogoOnlyConfirmsPathsAndKeepsParentColorUnapplied() throws Exception {
        StartupSettings parent = new StartupSettings(root); ColorPicker picker = parent.colorSettings(0, false); color(picker, 0x123456); SettingsSession.retain(picker);
        AppearanceSettings logo = parent.logoSettings(); Field paths = logo.getClass().getDeclaredField("paths"); paths.setAccessible(true);
        ((String[]) paths.get(logo))[0] = "logo.png"; SettingsSession.completePage(logo);
        assertFalse(logo.settingStates.dirty()); assertNotEquals(2, parent.settingStates.status(3)); assertEquals(2, parent.settingStates.status(10));
        assertEquals("logo.png", Theme.appearance().logo); assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
        assertEquals(1, SettingsSession.pendingCount(root));
    }
    @Test public void completingDetailPagesClearsTheirWarningButKeepsOtherPagesPending() throws Exception {
        ChatLayoutScreen chat = new ChatLayoutScreen(root); set(chat, "logOffset", 123); SettingsSession.retain(chat);
        jp.yellowmqo.clientfeatures.title.TitleSettingsScreen title = new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(root);
        set(title, "scale", 75); SettingsSession.retain(title);
        SettingsSession.completePage(title); assertFalse(title.settingStates.dirty());
        assertEquals(1, SettingsSession.pendingCount(root)); SettingsSession.completePage(chat);
        assertFalse(chat.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(root));
        set(chat, "logOffset", 124); SettingsSession.retain(chat); assertEquals(1, SettingsSession.pendingCount(root));
    }
    @SuppressWarnings("unchecked") @Test public void enabledControlsHaveNoIndividualResetAndParentColorControlsRemain() throws Exception {
        Field buttons = GuiScreen.class.getDeclaredField("buttonList"); buttons.setAccessible(true);
        for (SettingsScreen screen : new SettingsScreen[] {root, new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(root)}) {
            screen.width = 427; screen.height = 216; screen.initGui();
            for (GuiButton button : (List<GuiButton>) buttons.get(screen)) if (button instanceof SettingResetButton) {
                assertNotSame(root, screen);
                assertNotEquals(jp.yellowmqo.clientfeatures.title.TitleSettingsScreen.SKIN_ENABLED, ((SettingResetButton) button).setting);
            }
        }
        StartupSettings parent = new StartupSettings(root); parent.width = 427; parent.height = 216; parent.initGui();
        // テーマと10色です。
        assertEquals(11, ((List<GuiButton>) buttons.get(parent)).stream().filter(button -> button instanceof SettingResetButton).count());
    }

    @Test public void notchWheelDraftSurvivesNavigationAndUsesNormalSettingsActions() throws Exception {
        String route = RtmToolsSettings.TITLE + "/1";
        RtmToolsScreen page = (RtmToolsScreen) SettingsNavigation.navigate(root, route);
        page.width = 427;
        page.height = 216;
        Method action = RtmToolsScreen.class.getDeclaredMethod("actionPerformed", GuiButton.class);
        action.setAccessible(true);
        GuiButton mode = new GuiButton(RtmToolsScreen.WHEEL_MODE, 0, 0, "");
        assertEquals(0, SettingsSession.pendingCount(page));
        action.invoke(page, mode);
        action.invoke(page, mode);
        action.invoke(page, new GuiButton(RtmToolsScreen.WHEEL_ENABLED, 0, 0, ""));
        page.selectSection(0);
        SettingsSession.retain(page);

        assertFalse(RtmToolsSettings.masterControllerWheel);
        assertEquals(RtmToolsSettings.defaultWheelMode(), RtmToolsSettings.masterControllerWheelMode);
        List<PendingChange> pending = SettingsSession.pendingChanges(root);
        assertEquals(2, pending.size());
        for (PendingChange change : pending) {
            assertEquals(route, change.route);
            assertSame(page, change.destination(root));
            assertEquals(1, page.section());
        }
        SettingsSession.discardPending(root, pending);
        assertEquals(0, SettingsSession.pendingCount(root));
        assertFalse(page.canResetSetting(RtmToolsScreen.WHEEL_MODE));

        action.invoke(page, mode);
        action.invoke(page, mode);
        action.invoke(page, new GuiButton(RtmToolsScreen.WHEEL_ENABLED, 0, 0, ""));
        SettingsSession.completePage(page);
        // 初期値の「切り替え」から2回進めると「長押し」になります。
        assertTrue(RtmToolsSettings.masterControllerWheel);
        assertEquals(RtmToolsSettings.WheelMode.HOLD_NOTCH, RtmToolsSettings.masterControllerWheelMode);
        assertEquals(0, SettingsSession.pendingCount(root));
        page.resetSetting(RtmToolsScreen.WHEEL_MODE);
        assertEquals(1, SettingsSession.pendingCount(page));
        page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(2, SettingsSession.pendingCount(page));
        SettingsSession.discardPending(page, SettingsSession.pendingChanges(page));
        assertEquals(0, SettingsSession.pendingCount(page));
        assertTrue(RtmToolsSettings.masterControllerWheel);
        assertEquals(RtmToolsSettings.WheelMode.HOLD_NOTCH, RtmToolsSettings.masterControllerWheelMode);
        SettingsSession.applyChanges(root);
        RtmToolsSettings.load();
        assertTrue(RtmToolsSettings.masterControllerWheel);
        assertEquals(RtmToolsSettings.WheelMode.HOLD_NOTCH, RtmToolsSettings.masterControllerWheelMode);
    }
}
