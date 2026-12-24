package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class StartupSettingsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void rtmSiblingPageAndPickersShareParentDraftKeysAndResets() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        SettingsNavigation navigation = new SettingsNavigation(true);
        SettingsNavigation.Entry logo = null, rtmEntry = null;
        for (SettingsNavigation.Entry entry : navigation.allEntries()) {
            if (entry.key.equals("DawnCanvas/logo")) logo = entry;
            if (entry.key.equals("DawnCanvas/rtm")) rtmEntry = entry;
        }
        assertNotNull(logo); assertNotNull(rtmEntry);
        assertEquals(logo.parent, rtmEntry.parent); assertEquals(logo.depth, rtmEntry.depth);
        assertFalse(new SettingsNavigation(false).allEntries().stream().anyMatch(entry -> entry.key.startsWith("DawnCanvas/rtm")));
        StartupSettings parent = new StartupSettings(null, true);
        RtmSettings rtm = parent.rtmSettings();
        for (int i = 0; i < 2; i++) {
            ColorPicker picker = rtm.colorSettings(i);
            Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, i == 0 ? 0x112233 : 0x445566);
            picker.previewDraft();
            String key = StartupSettings.class.getName() + ":4:" + (i + 1);
            assertEquals(picker.draftValues().get(key), rtm.draftValues().get(key));
        }
        rtm.applyDraft(); parent.applyDraft();
        assertArrayEquals(new int[] {0x112233, 0x445566}, Theme.rtmBarColors());
        ColorPicker lower = parent.colorSettings(5, false);
        Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(lower, 0x778899);
        lower.previewDraft(); parent.applyDraft();
        assertEquals(0x778899, Theme.lowerBarColor());
        assertArrayEquals(new int[] {0x112233, 0x445566}, Theme.rtmBarColors());
        parent.settingStates.defaults(4); parent.applyDraft();
        assertArrayEquals(new int[] {Theme.defaults()[4], Theme.defaults()[4]}, Theme.rtmBarColors());
        assertEquals(0x778899, Theme.lowerBarColor());
    }

    @Test public void rtmOptionIsConditionalFitsAndParticipatesInDrafts() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        for (boolean detected : new boolean[] {false, true}) {
            for (int height : new int[] {216, 240, 270, 280, 320, 480}) {
                StartupSettings screen = new StartupSettings(null, detected);
                screen.width = 320; screen.height = height; screen.initGui();
                GuiButton toggle = null;
                for (GuiButton button : buttons(screen)) if (button.displayString.equals("RTM設定")) toggle = button;
                assertEquals(detected, toggle != null);
                if (!detected) continue;
                for (GuiButton button : buttons(screen)) if (button != toggle) assertFalse("RTMの切り替えと操作ボタンが重なっています",
                    toggle.xPosition < button.xPosition + button.width && toggle.xPosition + toggle.width > button.xPosition
                    && toggle.yPosition < button.yPosition + button.height && toggle.yPosition + toggle.height > button.yPosition);
                RtmSettings rtm = screen.rtmSettings();
                assertEquals("DawnCanvas/rtm", SettingsNavigation.selection(rtm));
                rtm.width = 320; rtm.height = height; rtm.initGui();
                rtm.actionPerformed(new GuiButton(0, 0, 0, "")); rtm.applyDraft();
                assertTrue(screen.settingStates.dirty());
                assertTrue(Theme.rtmLoading());
                PendingChange change = PendingChange.of(StartupSettings.class.getName() + ":4:0");
                assertEquals("DawnCanvas/rtm", change.route); assertEquals(StartupSettings.RTM_TOGGLE, change.control);
                screen.applyDraft(); assertFalse(Theme.rtmLoading());
                screen.settingStates.defaults(4); screen.applyDraft(); assertTrue(Theme.rtmLoading());
            }
        }
    }

    @Test public void rtmAndColorTabsUseTheSameDraftWithoutApplyingIt() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        StartupSettings startup = new StartupSettings(null, true);
        startup.width = 320;
        startup.height = 216;
        startup.selectSection(2);
        startup.initGui();
        GuiButton toggle = buttons(startup).stream().filter(button -> button.id == StartupSettings.RTM_TOGGLE).findFirst().get();
        assertTrue(toggle.enabled);
        GuiButton firstTab = buttons(startup).stream().filter(button -> button.displayString.equals("配色")).findFirst().get();
        GuiButton rightTab = buttons(startup).stream().filter(button -> button.displayString.equals("RTM設定")).findFirst().get();
        GuiButton upperColor = buttons(startup).stream().filter(button -> button.id == StartupSettings.RTM_UPPER).findFirst().get();
        assertEquals(firstTab.xPosition, toggle.xPosition);
        assertEquals(firstTab.xPosition, upperColor.xPosition);
        assertEquals(rightTab.xPosition + rightTab.width, toggle.xPosition + toggle.width);
        startup.actionPerformed(toggle);
        ColorPicker upper = startup.rtmColorSettings(0);
        Field color = ColorPicker.class.getDeclaredField("color");
        color.setAccessible(true);
        color.setInt(upper, 0x123456);
        upper.previewDraft();
        startup.selectSection(0);
        startup.initGui();
        startup.selectSection(2);
        startup.initGui();
        assertEquals(0x123456, startup.draftValues().get(StartupSettings.class.getName() + ":4:1"));
        assertFalse((Boolean) startup.draftValues().get(StartupSettings.class.getName() + ":4:0"));
        assertTrue(Theme.rtmLoading());
        startup.resetSetting(StartupSettings.RTM_UPPER);
        assertEquals(Theme.defaults()[4], startup.draftValues().get(StartupSettings.class.getName() + ":4:1"));
        startup.restoreSettings();
        assertTrue((Boolean) startup.draftValues().get(StartupSettings.class.getName() + ":4:0"));
    }

    private StartupSettings screen(int width, int height) {
        StartupSettings screen = new StartupSettings(null);
        screen.width = width; screen.height = height; screen.initGui();
        return screen;
    }

    @SuppressWarnings("unchecked") private List<GuiButton> buttons(GuiScreen screen) throws Exception {
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true);
        return (List<GuiButton>) field.get(screen);
    }

    @Test public void colorControlsAndFooterFitAtSmallAndLargeSizes() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "clientfeatures.properties"));
        for (int width : new int[] {320, 427, 640}) for (int height : new int[] {216, 240, 270, 280, 320, 480, 720}) {
            StartupSettings screen = screen(width, height);
            java.util.Set<Integer> shown = new java.util.HashSet<Integer>();
            // 収まらない画面では、同じ並びのままスクロールしてすべての色へ届きます。
            for (int offset = 0; offset <= screen.maxScroll(); offset += StartupSettings.ROW) {
                screen.scrollBy(-10000); screen.scrollBy(offset); screen.initGui();
                for (GuiButton button : buttons(screen)) if (button.visible && (button instanceof ColorButton || button.id == StartupSettings.THEME)) {
                    shown.add(button.id);
                    assertTrue(button.yPosition >= StartupSettings.AREA_TOP && button.yPosition + button.height <= screen.areaBottom());
                    assertEquals(20, button.height);
                }
            }
            assertEquals(11, shown.size());
            assertEquals(height < 284, screen.maxScroll() > 0);
            List<GuiButton> buttons = new java.util.ArrayList<GuiButton>(buttons(screen));
            int colorCount = 0, footerCount = 0;
            int previousBarBottom = 0;
            for (GuiButton a : buttons) {
                if (a instanceof ColorButton) colorCount++;
                if (!a.visible) continue;
                if (a.id >= 14 && a.id <= 16) {
                    assertEquals(SettingsViewport.panelLeft(width) + 10, a.xPosition);
                    assertTrue(a.yPosition >= previousBarBottom);
                    previousBarBottom = a.yPosition + a.height;
                }
                if (a.yPosition == height - 28) footerCount++;
                if (a.displayString.equals("ロゴ")) { assertEquals(8, a.yPosition); assertEquals(20, a.height); }
                assertTrue(a.xPosition >= 0 && a.xPosition + a.width <= width);
                assertTrue(a.yPosition >= 0 && a.yPosition + a.height <= height);
                for (GuiButton b : buttons) if (a != b && b.visible) assertFalse("操作ボタンが重なっています",
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                    && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
            }
            assertEquals(10, colorCount); assertEquals(2, footerCount);
        }
    }

    @Test public void restoringDefaultsAndUndoingThemKeepsSavedConfigurationUntouched() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "clientfeatures.properties"));
        int[] colors = {0x123456, 0x234567, 0x345678, 0x456789, 0x56789A};
        Theme.save(true, colors, new Appearance("logo.png", "rail.gif", new int[] {1, 2, 3}));
        StartupSettings screen = screen(320, 240);
        screen.settingStates.defaults(); screen.refreshSettings();
        assertArrayEquals(Appearance.defaults().memory(), screen.draftAppearance().memory());
        assertEquals("", screen.draftAppearance().logo); assertEquals("", screen.draftAppearance().forge);
        assertArrayEquals(colors, Theme.snapshot().colors());
        assertArrayEquals(new int[] {1, 2, 3}, Theme.appearance().memory());
        screen.settingStates.restore(); screen.refreshSettings();
        assertEquals("logo.png", screen.draftAppearance().logo); assertEquals("rail.gif", screen.draftAppearance().forge);
        assertArrayEquals(new int[] {1, 2, 3}, screen.draftAppearance().memory());
    }
    @Test public void eachColorHasItsOwnResetAndNavigationHasNone() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "clientfeatures.properties"));
        StartupSettings screen = screen(320, 216); int count = 0;
        for (GuiButton button : buttons(screen)) if (button instanceof SettingResetButton) {
            int id = ((SettingResetButton) button).setting;
            assertTrue(id == StartupSettings.THEME || id >= 10 && id <= 16 || id >= 20 && id < 23); count++;
        }
        assertEquals(11, count);
    }
}
