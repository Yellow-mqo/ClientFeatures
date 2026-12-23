package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class IndividualResetTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Object originalLocale;
    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        jp.yellowmqo.clientfeatures.skin.SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load(); jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.load();
        Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true);
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true); locale.set(null, originalLocale);
    }
    private void color(ColorPicker picker, int value) throws Exception {
        Field field = ColorPicker.class.getDeclaredField("color"); field.setAccessible(true); field.setInt(picker, value);
    }
    @SuppressWarnings("unchecked") private List<GuiButton> buttons(SettingsScreen screen) throws Exception {
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true); return (List<GuiButton>) field.get(screen);
    }
    @Test public void parentColorResetAlsoUpdatesTheRetainedEditorAndKeepsTheOtherColor() throws Exception {
        int[] colors = Theme.defaults(); colors[0] = 0x123456; colors[1] = 0x234567; Theme.save(true, colors);
        FeatureScreen root = new FeatureScreen(null); StartupSettings parent = new StartupSettings(root);
        parent.width = 427; parent.height = 296; SettingsSession.begin(parent);
        ColorPicker first = parent.colorSettings(0, false), second = parent.colorSettings(1, false);
        color(first, 0x456789); SettingsSession.retain(first); color(second, 0x56789A); SettingsSession.retain(second);
        parent.resetSetting(10);
        String key = StartupSettings.class.getName() + ":";
        assertEquals(Theme.defaults()[0], parent.draftValues().get(key + "10:0"));
        assertEquals(Theme.defaults()[0], first.draftValues().get(key + "10:0"));
        assertEquals(0x56789A, second.draftValues().get(key + "11:0"));
        first.previewDraft(); first.discardPreview(); assertEquals(Theme.defaults()[0], parent.draftValues().get(key + "10:0"));
        assertTrue(first.settingStates.dirty()); assertTrue(parent.settingStates.dirty());
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals(2, SettingsSession.pendingCount(root));
        SettingsSession.applyChanges(root);
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0)); assertEquals(0x56789A, Theme.snapshot().color(1));
    }
    @Test public void frameIndividualAndAllDefaultsKeepEditsStagedAndSynchronizeColor() throws Exception {
        jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textColor = 0x123456;
        jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.offsetX = 99;
        jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.save();
        FeatureScreen root = new FeatureScreen(null); GuiFrameScopeConfig frame = new GuiFrameScopeConfig(root, () -> {});
        frame.width = 427; frame.height = 296; SettingsSession.begin(frame);
        ColorPicker picker = frame.colorSettings(false); color(picker, 0x654321); SettingsSession.retain(picker);
        frame.resetSetting(6); String prefix = frame.getClass().getName() + ":";
        assertEquals(0xFFFFFF, frame.draftValues().get(prefix + "6:0")); assertEquals(0xFFFFFF, picker.draftValues().get(prefix + "6:0"));
        assertEquals(99, frame.draftValues().get(prefix + "2:0")); assertTrue(frame.canResetSetting(2)); assertFalse(frame.canResetSetting(6));
        assertEquals(0x123456, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textColor);
        frame.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(4, frame.draftValues().get(prefix + "2:0")); assertEquals(99, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.offsetX);
        SettingsSession.applyChanges(root);
        assertEquals(4, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.offsetX); assertEquals(0xFFFFFF, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textColor);
    }
    @Test public void frameResetControlsFitBesideSlidersAndStayReachableWhenScrolled() throws Exception {
        for (int width : new int[] {320, 427, 640}) for (int height : new int[] {216, 400, 460}) {
            GuiFrameScopeConfig frame = new GuiFrameScopeConfig(null, () -> {}); frame.width = width; frame.height = height;
            frame.initGui();
            java.util.Set<Integer> reachable = new java.util.HashSet<Integer>();
            for (int section : new int[] {0, 2}) {
                frame.selectNavigationSection(section); frame.layoutGlobalActions();
                for (GuiButton a : buttons(frame)) if (a.visible) {
                    if (a instanceof SettingResetButton) reachable.add(((SettingResetButton) a).setting);
                    assertTrue(a.xPosition >= 0 && a.xPosition + a.width <= width);
                    assertTrue(a.yPosition >= 0 && a.yPosition + a.height <= height);
                    for (GuiButton b : buttons(frame)) if (a != b && b.visible) assertFalse("操作ボタンが重なっています",
                        a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                        && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
                }
                if (height == 460) assertEquals(11, reachable.size());
            }
            assertEquals(11, reachable.size());
        }
    }
    @Test public void frameBulkDefaultsIncludesSettingsOutsideTheVisibleRowsAndDisablesAfterReset() throws Exception {
        GuiFrameScopeConfig frame = new GuiFrameScopeConfig(null, () -> {}); frame.width = 427; frame.height = 216;
        frame.selectNavigationSection(0); frame.initGui();
        for (GuiButton button : buttons(frame)) if (button.id == 12) assertFalse(button.enabled);
        ((SettingsScreen) frame).writeDraftValues(java.util.Collections.<String, Object>singletonMap(frame.getClass().getName() + ":2:0", 123));
        frame.initGui();
        for (GuiButton button : buttons(frame)) if (button.id == 12) assertTrue(button.enabled);
        frame.resetSetting(SettingsScreen.ALL_SETTINGS);
        for (GuiButton button : buttons(frame)) if (button.id == 12) assertFalse(button.enabled);
        assertTrue(frame.settingStates.isDefault());
    }
    @Test public void titleBulkDefaultsUsesTabDraftInsteadOfStaleRuntimeValues() throws Exception {
        FeatureScreen root = new FeatureScreen(null);
        for (boolean savedCustom : new boolean[] {false, true}) {
            int initial = jp.yellowmqo.clientfeatures.skin.SkinSettings.DEFAULT_SCALE, custom = 50;
            jp.yellowmqo.clientfeatures.skin.SkinSettings.scale = savedCustom ? custom : initial;
            jp.yellowmqo.clientfeatures.skin.SkinSettings.save();
            SettingsScreen parent = new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(root); parent.width = 427; parent.height = 216;
            String key = parent.getClass().getName() + ":24:0";
            parent.writeDraftValues(java.util.Collections.<String, Object>singletonMap(key, savedCustom ? initial : custom));
            SettingsSession.retain(parent); parent.initGui();
            assertEquals(!savedCustom, parent.canResetSetting(SettingsScreen.ALL_SETTINGS));
            for (GuiButton button : buttons(parent)) if (button.id == SettingStates.DEFAULTS) assertEquals(!savedCustom, button.enabled);
            if (!savedCustom) {
                parent.resetSetting(SettingsScreen.ALL_SETTINGS);
                assertFalse(parent.canResetSetting(SettingsScreen.ALL_SETTINGS));
                assertEquals(initial, parent.draftValues().get(key));
            }
            SettingsSession.cancelChanges();
        }
    }
    @Test public void textureResetRestoresCheckboxAndImageWhileKeepingOtherPanoramaSettings() {
        jp.yellowmqo.clientfeatures.title.TitleSettings.panorama = "1.21";
        jp.yellowmqo.clientfeatures.title.TitleSettings.image = "saved.png";
        jp.yellowmqo.clientfeatures.title.TitleSettings.blur = 2.5;
        for (int changed = 1; changed <= 3; changed++) {
            SettingsScreen screen = new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(null);
            String prefix = screen.getClass().getName() + ":";
            java.util.Map<String, Object> edits = new java.util.LinkedHashMap<String, Object>();
            if ((changed & 1) != 0) edits.put(prefix + "8:0", true);
            if ((changed & 2) != 0) edits.put(prefix + "9:0", "edited.png");
            screen.writeDraftValues(edits);
            assertTrue(screen.canResetSetting(9)); assertEquals(2, screen.settingStates.status(8));
            screen.resetDraft(9);
            assertEquals(false, screen.draftValues().get(prefix + "8:0"));
            assertEquals("", screen.draftValues().get(prefix + "9:0"));
            assertEquals("1.21", screen.draftValues().get(prefix + "4:0"));
            assertEquals(2.5, screen.draftValues().get(prefix + "2:0"));
            assertFalse(screen.canResetSetting(9)); assertTrue(screen.settingStates.dirty());
            assertEquals("saved.png", jp.yellowmqo.clientfeatures.title.TitleSettings.image);
            screen.settingStates.restore();
            assertEquals(false, screen.draftValues().get(prefix + "8:0"));
            assertEquals("saved.png", screen.draftValues().get(prefix + "9:0"));
            assertFalse(screen.settingStates.dirty());
        }
    }
}
