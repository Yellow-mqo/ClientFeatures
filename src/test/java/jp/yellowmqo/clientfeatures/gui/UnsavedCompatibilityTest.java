package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import jp.yellowmqo.clientfeatures.skin.*;
import jp.yellowmqo.clientfeatures.title.*;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class UnsavedCompatibilityTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private FeatureScreen root;
    private Object originalLocale;
    @Before public void initialize() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file);
        SkinSettings.load(); TitleSettings.load(); FrameScopeConfig.load(); jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.load(); jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load();
        Field locale = field(net.minecraft.client.resources.I18n.class, "i18nLocale");
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 216;
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        field(net.minecraft.client.resources.I18n.class, "i18nLocale").set(null, originalLocale);
    }
    private Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }
    private void color(ColorPicker picker, int color) throws Exception { field(ColorPicker.class, "color").setInt(picker, color); }
    @SuppressWarnings("unchecked") private List<GuiButton> buttons(SettingsScreen screen) throws Exception {
        return (List<GuiButton>) field(GuiScreen.class, "buttonList").get(screen);
    }
    private void showChanges(List<PendingChange> changes) throws Exception {
        field(FeatureScreen.class, "changeChoices").set(root, changes); root.initGui();
    }
    @Test public void warningBackAndEscapeKeepDraftsRuntimeAndFileUnchanged() throws Exception {
        SettingsSession.begin(root);
        StartupSettings parent = new StartupSettings(root); ColorPicker picker = parent.colorSettings(0, false);
        color(picker, 0x123456); SettingsSession.retain(picker);
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.TITLE)); feature.setEnabled(!feature.enabled());
        byte[] original = Files.readAllBytes(file.toPath()); Properties staged = UnifiedConfig.snapshot();
        for (boolean escape : new boolean[] {false, true}) {
            showChanges(SettingsSession.pendingChanges(root));
            if (escape) root.keyTyped('\0', 1); else root.actionPerformed(new GuiButton(-5, 0, 0, "戻る"));
            assertNull(field(FeatureScreen.class, "changeChoices").get(root));
            assertTrue(UnifiedConfig.editing()); assertEquals(staged, UnifiedConfig.snapshot());
            assertEquals(2, SettingsSession.pendingCount(root)); assertTrue(picker.settingStates.dirty());
            assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        }
    }
    @Test public void oneMousePressCannotActivateNewButtonsAfterTheListChanges() {
        List<Integer> activated = new ArrayList<Integer>();
        SettingsScreen screen = new SettingsScreen() {
            @Override public GuiScreen settingsParent() { return null; }
            @Override protected boolean showsGlobalActions() { return false; }
            @Override protected void pressSettingButton(GuiButton button) { actionPerformed(button); }
            @Override @SuppressWarnings("unchecked") public void initGui() {
                buttonList.clear(); buttonList.add(new GuiButton(0, 0, 0, 100, 20, "戻る"));
            }
            @Override @SuppressWarnings("unchecked") protected void actionPerformed(GuiButton button) {
                activated.add(button.id); buttonList.clear();
                buttonList.add(new GuiButton(1, 200, 0, 100, 20, "詳細"));
                buttonList.add(new GuiButton(2, 0, 0, 100, 20, "完了"));
            }
        };
        screen.initGui(); screen.mouseClicked(10, 10, 0);
        assertEquals(Collections.singletonList(0), activated);
    }
    @Test public void warningOnlyAddsDiscardAboveBackAndKeepsPaginationSeparate() throws Exception {
        SettingsSession.begin(root);
        List<PendingChange> changes = new ArrayList<PendingChange>();
        for (int i = 0; i < 30; i++) changes.add(PendingChange.of("enabled:DawnCanvas"));
        for (int width : new int[] {320, 427, 640}) for (int height : new int[] {216, 296, 456}) {
            root.width = width; root.height = height; showChanges(changes);
            GuiButton discard = null, back = null;
            for (GuiButton a : buttons(root)) {
                if (a.id == -8) discard = a;
                if (a.id == -5) back = a;
                assertFalse(a.displayString.contains("適用"));
                assertTrue(a.xPosition >= 0 && a.xPosition + a.width <= width);
                assertTrue(a.yPosition >= 0 && a.yPosition + a.height <= height);
                for (GuiButton b : buttons(root)) if (a != b) assertFalse("一覧の操作が重なっています",
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                    && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
            }
            assertNotNull(discard); assertNotNull(back); assertEquals("すべて破棄", discard.displayString);
            assertEquals(4, back.yPosition - discard.yPosition - discard.height);
        }
    }
    @Test public void discardListedChangesKeepsCompletedChangesAndTheSessionOpen() throws Exception {
        SettingsSession.begin(root);
        StartupSettings parent = new StartupSettings(root); ColorPicker completed = parent.colorSettings(0, false);
        color(completed, 0x123456); SettingsSession.completePage(completed);
        ColorPicker pending = parent.colorSettings(1, false); color(pending, 0x654321); SettingsSession.retain(pending);
        ChatLayoutScreen chat = new ChatLayoutScreen(root);
        field(chat.getClass(), "logOffset").setInt(chat, 123); SettingsSession.retain(chat); chat.applyDraft();
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf("DawnCanvas")); feature.setEnabled(!feature.enabled());
        byte[] original = Files.readAllBytes(file.toPath());
        showChanges(SettingsSession.pendingChanges(root)); assertEquals(3, SettingsSession.pendingCount(root));
        root.actionPerformed(new GuiButton(-8, 0, 0, "すべて破棄"));
        assertNull(field(FeatureScreen.class, "changeChoices").get(root));
        assertTrue(UnifiedConfig.editing()); assertEquals(0, SettingsSession.pendingCount(root));
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals(Theme.defaults()[1], Theme.snapshot().color(1));
        assertEquals(80, jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp); assertFalse(feature.enabled());
        assertFalse(parent.settingStates.dirty()); assertFalse(pending.settingStates.dirty()); assertFalse(chat.settingStates.dirty());
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.applyChanges(root); assertEquals(0x123456, Theme.snapshot().color(0));
        assertEquals("0x123456", UnifiedConfig.snapshot().getProperty("dawncanvas.background"));
    }
    @Test public void discardOnlyRestoresTheKeysIncludedInTheList() throws Exception {
        SettingsSession.begin(root); StartupSettings parent = new StartupSettings(root);
        ColorPicker first = parent.colorSettings(0, false), second = parent.colorSettings(1, false);
        color(first, 0x123456); SettingsSession.retain(first); color(second, 0x654321); SettingsSession.retain(second);
        PendingChange listed = PendingChange.of(StartupSettings.class.getName() + ":10:0");
        SettingsSession.discardPending(root, Collections.singletonList(listed));
        assertEquals(1, SettingsSession.pendingCount(root)); assertEquals("DawnCanvas/color/1", SettingsSession.pendingChanges(root).get(0).route);
        assertFalse(first.settingStates.dirty()); assertTrue(second.settingStates.dirty());
    }
    @Test public void openingEveryStartupColorAfterParentResetKeepsItDirty() throws Exception {
        int[] colors = {0x123456, 0x234567, 0x345678, 0x456789, 0x56789A};
        int[] memory = {0x6789AB, 0x789ABC, 0x89ABCD};
        Theme.save(true, colors, new Appearance("", "", memory)); SettingsSession.begin(root);
        for (boolean all : new boolean[] {false, true}) for (int id : new int[] {10, 11, 12, 13, 14, 20, 21, 22}) {
            StartupSettings parent = new StartupSettings(root); parent.width = 427; parent.height = 296;
            parent.resetSetting(all ? SettingsScreen.ALL_SETTINGS : id);
            ColorPicker picker = parent.colorSettings(id >= 20 ? id - 20 : id - 10, id >= 20);
            assertTrue("色の項目: " + id, picker.settingStates.dirty());
            picker.settingStates.restore(); assertFalse(picker.settingStates.dirty());
            assertEquals(id >= 20 ? memory[id - 20] : colors[id - 10], picker.draftValues().values().iterator().next());
        }
    }
    @Test public void restoringParentSynchronizesRetainedStartupColorsAndMemory() throws Exception {
        SettingsSession.begin(root); StartupSettings parent = new StartupSettings(root); parent.width = 427; parent.height = 296;
        ColorPicker first = parent.colorSettings(0, false), second = parent.colorSettings(2, true);
        color(first, 0x123456); SettingsSession.retain(first); color(second, 0x234567); SettingsSession.retain(second);
        assertEquals(2, SettingsSession.pendingCount(root)); parent.restoreSettings();
        assertEquals(0, SettingsSession.pendingCount(root)); assertFalse(first.settingStates.dirty()); assertFalse(second.settingStates.dirty());
        SettingsSession.applyChanges(root); assertArrayEquals(Theme.defaults(), Theme.snapshot().colors());
        assertArrayEquals(Appearance.defaults().memory(), Theme.appearance().memory());
    }
    @Test public void frameTextAndAlphaColorsInheritResetAndRestoreState() throws Exception {
        FrameScopeConfig.textColor = 0x123456; FrameScopeConfig.backgroundColor = 0x40123456; FrameScopeConfig.save();
        SettingsSession.begin(root); GuiFrameScopeConfig frame = new GuiFrameScopeConfig(root, () -> {});
        frame.width = 427; frame.height = 296;
        for (boolean background : new boolean[] {false, true}) {
            frame.resetSetting(background ? 7 : 6);
            ColorPicker picker = frame.colorSettings(background); assertTrue(picker.settingStates.dirty());
            SettingsSession.retain(picker); frame.restoreSettings();
            assertFalse(picker.settingStates.dirty()); assertEquals(0, SettingsSession.pendingCount(root));
            assertEquals(background ? 0x40123456 : 0x123456, picker.draftValues().values().iterator().next());
        }
    }
    @Test public void logoResetAndRestoreSynchronizeNewAndRetainedEditors() throws Exception {
        Theme.save(true, Theme.defaults(), new Appearance("logo.png", "forge.png", Appearance.defaults().memory()));
        SettingsSession.begin(root); StartupSettings parent = new StartupSettings(root); parent.width = 427; parent.height = 296;
        parent.resetSetting(3); AppearanceSettings logo = parent.logoSettings(); assertTrue(logo.settingStates.dirty());
        SettingsSession.retain(logo); parent.restoreSettings(); assertFalse(logo.settingStates.dirty());
        assertEquals(0, SettingsSession.pendingCount(root)); parent.resetSetting(3);
        assertTrue(logo.settingStates.dirty()); assertEquals(2, SettingsSession.pendingCount(root));
        SettingsSession.discardPending(root, SettingsSession.pendingChanges(root));
        assertEquals(0, SettingsSession.pendingCount(root)); assertFalse(logo.settingStates.dirty());
        assertEquals("logo.png", Theme.appearance().logo); assertEquals("forge.png", Theme.appearance().forge);
    }
    @Test public void titleResetKeepsChangesInBothTabsPending() throws Exception {
        SkinSettings.scale = 120; SkinSettings.save(); TitleSettings.blur = 2.5; TitleSettings.speed = 2.0; TitleSettings.save();
        SettingsSession.begin(root); TitleSettingsScreen title = new TitleSettingsScreen(root); title.width = 427; title.height = 296;
        // 「すべて既定値へ戻す」は開いているタブの項目だけを戻します。
        SettingsSession.retain(title); title.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(1, SettingsSession.pendingCount(root));
        assertEquals(0, title.section());
        assertEquals(SkinSettings.DEFAULT_SCALE, title.draftValues().get(TitleSettingsScreen.class.getName() + ":24:0"));
        title.selectSection(1);
        assertEquals((Object) 2.5, title.draftValues().get(TitleSettingsScreen.class.getName() + ":2:0"));
        // パノラマのタブはテスト環境で画面を作り直せないため、戻す処理だけを呼びます。
        ((SettingsScreen) title).resetDraft(SettingsScreen.ALL_SETTINGS);
        assertEquals(3, SettingsSession.pendingCount(root));
        assertEquals(0.0, title.draftValues().get(TitleSettingsScreen.class.getName() + ":2:0"));
        SettingsSession.discardPending(root, SettingsSession.pendingChanges(root));
        assertEquals(0, SettingsSession.pendingCount(root)); assertFalse(title.settingStates.dirty());
        assertEquals(120, SkinSettings.scale); assertEquals(2.5, TitleSettings.blur, 0); assertEquals(2.0, TitleSettings.speed, 0);
    }
    @Test public void rtmTabsKeepBothDraftsAndPendingLinksUntilCompletionOrCancellation() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen chat = SettingsNavigation.navigate(root, "RTM Tools/1");
        String prefix = chat.getClass().getName() + ":";
        String wheel = prefix + jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.WHEEL_ENABLED + ":0";
        chat.writeDraftValues(Collections.<String, Object>singletonMap(wheel, true));
        assertSame(chat, SettingsNavigation.navigate(chat, "RTM Tools/0"));
        chat.writeDraftValues(Collections.<String, Object>singletonMap(prefix + "4:0", true));
        assertSame(chat, SettingsNavigation.navigate(chat, "RTM Tools/1"));
        assertEquals(true, chat.draftValues().get(wheel));
        List<PendingChange> changes = SettingsSession.pendingChanges(chat);
        assertEquals(2, changes.size());
        assertNull(PendingChange.sharedDestination(changes));
        assertEquals("RTM Tools/0", SettingsNavigation.selection(PendingChange.of(prefix + "4:0").destination(root)));
        assertEquals("RTM Tools/1", SettingsNavigation.selection(PendingChange.of(wheel).destination(root)));
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheel);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.creativeInventory);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsScreen other = SettingsNavigation.navigate(chat, "TitleCanvas/0");
        assertSame(chat, SettingsNavigation.navigate(other, "RTM Tools/1"));
        assertEquals(true, chat.draftValues().get(prefix + "4:0"));
        SettingsSession.completePage(chat);
        assertEquals(0, SettingsSession.pendingCount(root));
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheel);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.creativeInventory);
        SettingsSession.cancelChanges();
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheel);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.creativeInventory);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void rtmGuiDraftsKeepTheirDestinationAndSupportCompletionCancellationAndDefaults() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen chat = SettingsNavigation.navigate(root, "RTM Tools/2");
        String key = chat.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.THIRD_PERSON_CAB + ":0";
        String alignment = chat.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.INVENTORY_ALIGNMENT + ":0";
        chat.writeDraftValues(Collections.<String, Object>singletonMap(key, true));
        chat.writeDraftValues(Collections.<String, Object>singletonMap(alignment, true));
        String pages = chat.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.CUSTOM_BUTTON_PAGES + ":0";
        chat.writeDraftValues(Collections.<String, Object>singletonMap(pages, true));
        assertEquals("RTM Tools/2", SettingsNavigation.selection(PendingChange.of(pages).destination(root)));
        assertFalse(PendingChange.of(pages).showsUnsavedStatus());
        String handles = chat.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.OFFSET_HANDLES + ":0";
        chat.writeDraftValues(Collections.<String, Object>singletonMap(handles, true));
        assertEquals("RTM Tools/2", SettingsNavigation.selection(PendingChange.of(handles).destination(root)));
        assertEquals("RTM Tools/2", SettingsNavigation.selection(PendingChange.of(key).destination(root)));
        assertEquals("RTM Tools/2", SettingsNavigation.selection(PendingChange.of(alignment).destination(root)));
        assertEquals("RTM Tools/2", PendingChange.sharedDestination(SettingsSession.pendingChanges(chat)).route);
        assertFalse(PendingChange.of(key).showsUnsavedStatus());
        SettingsScreen other = SettingsNavigation.navigate(chat, "TitleCanvas/0");
        assertSame(chat, SettingsNavigation.navigate(other, "RTM Tools/2"));
        assertEquals(true, chat.draftValues().get(key));
        assertEquals(true, chat.draftValues().get(alignment));
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.thirdPersonCab);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.inventoryAlignment);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.completePage(chat);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.thirdPersonCab);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.inventoryAlignment);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.customButtonPages);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.offsetHandles);
        assertEquals(0, SettingsSession.pendingCount(chat));
        chat.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(false, chat.draftValues().get(key));
        assertEquals(false, chat.draftValues().get(alignment));
        assertEquals(false, chat.draftValues().get(pages));
        chat.restoreSettings();
        assertEquals(true, chat.draftValues().get(pages));
        assertEquals(true, chat.draftValues().get(handles));
        assertEquals(true, chat.draftValues().get(key));
        assertEquals(true, chat.draftValues().get(alignment));
        SettingsSession.cancelChanges();
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.thirdPersonCab);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.inventoryAlignment);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.customButtonPages);
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.offsetHandles);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void automaticBoardingDraftSupportsConditionalEditingWarningsAndSessionActions() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen screen = SettingsNavigation.navigate(root, "RTM Tools/1");
        String prefix = screen.getClass().getName() + ":";
        int control = jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen.WHEEL_AUTO_ON_MOUNT;
        String key = prefix + control + ":0";
        for (jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.WheelMode mode : jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.WheelMode.values()) {
            screen.writeDraftValues(Collections.<String, Object>singletonMap(prefix + "9:0", mode)); screen.initGui();
            assertEquals(mode == jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.WheelMode.TOGGLE,
                buttons(screen).stream().filter(button -> button.id == control).findFirst().get().enabled);
        }
        screen.writeDraftValues(Collections.<String, Object>singletonMap(key, true));
        screen.initGui();
        assertTrue(PendingChange.of(key).showsUnsavedStatus());
        assertEquals("RTM Tools/1", PendingChange.of(key).route);
        SettingsNavigation.navigate(screen, "overview");
        assertTrue(SettingsSession.pendingChanges(root).stream().anyMatch(change -> change.key.equals(key)));
        assertSame(screen, PendingChange.of(key).destination(root));
        SettingsScreen other = SettingsNavigation.navigate(screen, "RTM Tools/2");
        assertSame(screen, SettingsNavigation.navigate(other, "RTM Tools/1"));
        assertEquals(true, screen.draftValues().get(key));
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheelAutoOnMount);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.completePage(screen);
        assertTrue(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheelAutoOnMount);
        assertEquals(0, SettingsSession.pendingCount(screen));
        screen.resetSetting(control); assertEquals(false, screen.draftValues().get(key));
        screen.restoreSettings(); assertEquals(true, screen.draftValues().get(key));
        screen.resetSetting(SettingsScreen.ALL_SETTINGS); assertEquals(false, screen.draftValues().get(key));
        SettingsSession.cancelChanges();
        assertFalse(jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.masterControllerWheelAutoOnMount);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void allRtmTabsAndControlsFitWithoutOverlapping() throws Exception {
        jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen screen = new jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen(root);
        for (int width : new int[] {320, 321, 427, 640, 853}) for (int height : new int[] {216, 296}) for (int tab = 0; tab < 3; tab++) {
            screen.width = width; screen.height = height; screen.selectSection(tab); screen.initGui();
            List<GuiButton> all = buttons(screen);
            GuiButton firstTab = all.stream().filter(button -> button.id == 10).findFirst().get();
            GuiButton lastTab = all.stream().filter(button -> button.id == 11).findFirst().get();
            int left = firstTab.xPosition, right = lastTab.xPosition + lastTab.width;
            assertEquals(left, all.stream().filter(button -> button.id == 12).findFirst().get().xPosition);
            // 3つ目のタブは2段目の全幅を使います。
            GuiButton bottomTab = all.stream().filter(button -> button.id == 12).findFirst().get();
            assertEquals(right, bottomTab.xPosition + bottomTab.width);
            assertFalse(all.stream().anyMatch(button -> button.id == 13));
            // 復元・数値調整を含めた設定行の全体幅を、タブ群の幅と比較します。
            Set<Integer> rows = new HashSet<Integer>();
            for (GuiButton button : all) if (button.yPosition >= 62 && button.yPosition < 152) rows.add(button.yPosition);
            for (int row : rows) {
                assertEquals(left, all.stream().filter(button -> button.yPosition == row).mapToInt(button -> button.xPosition).min().getAsInt());
                assertEquals(right, all.stream().filter(button -> button.yPosition == row).mapToInt(button -> button.xPosition + button.width).max().getAsInt());
            }
            for (GuiButton a : buttons(screen)) {
                assertTrue(a.xPosition >= 0 && a.xPosition + a.width <= width);
                assertTrue(a.yPosition >= 0 && a.yPosition + a.height <= height);
                if (a.id >= 10 && a.id < 13) assertTrue(a.width >= 130);
                for (GuiButton b : buttons(screen)) if (a != b) assertFalse("RTM Toolsの操作が重なっています: " + a.id + ", " + b.id,
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                    && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
            }
        }
    }
    @Test public void chatLayoutSplitsHeadsAndShiftIntoTabsWithAToggleUnderEach() throws Exception {
        ChatLayoutScreen screen = new ChatLayoutScreen(root);
        int[] toggles = {ChatLayoutScreen.HEADS, ChatLayoutScreen.SHIFT};
        for (int width : new int[] {320, 321, 427, 640, 853}) for (int height : new int[] {216, 296})
            for (int tab = 0; tab < 2; tab++) for (boolean shift : new boolean[] {false, true}) {
            field(ChatLayoutScreen.class, "shift").setBoolean(screen, shift);
            screen.width = width; screen.height = height; screen.selectSection(tab); screen.initGui();
            List<GuiButton> all = buttons(screen);
            final int current = tab;
            // 各タブには、そのタブの機能の有効・無効だけを置き、他のタブの設定は出しません。
            GuiButton toggle = all.stream().filter(button -> button.id == toggles[current] && !(button instanceof SettingResetButton)).findFirst().get();
            for (int other : toggles) if (other != toggles[tab]) assertFalse(all.stream().anyMatch(button -> button.id == other));
            int tabBottom = all.stream().filter(button -> button.id >= 20 && button.id < 22).mapToInt(button -> button.yPosition + button.height).max().getAsInt();
            assertTrue("切り替えはタブの下に置きます", toggle.yPosition >= tabBottom);
            boolean shiftRows = all.stream().anyMatch(button -> button.id == ChatLayoutScreen.LOG_OFFSET);
            assertEquals(tab == 1, shiftRows);
            for (GuiButton button : all) if (button.id == ChatLayoutScreen.LOG_OFFSET || button.id == ChatLayoutScreen.DRIVER_ONLY) {
                assertTrue(button.yPosition > toggle.yPosition);
                // ワールドの外では、上移動が有効でも実際のチャットでは調整できません。
                assertEquals(shift && button.id == ChatLayoutScreen.DRIVER_ONLY, button.enabled);
            }
            for (GuiButton a : all) {
                assertTrue(a.xPosition >= 0 && a.xPosition + a.width <= width);
                assertTrue(a.yPosition >= 0 && a.yPosition + a.height <= height);
                for (GuiButton b : all) if (a != b) assertFalse("Chat Layoutの操作が重なっています: " + a.id + ", " + b.id,
                    a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition
                    && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
            }
        }
    }
    @Test public void chatShiftIsAdjustedOnTheRealChatAndKeptAsADraft() throws Exception {
        assertEquals("Chat Shiftを有効にすると調整できます", ChatLayoutScreen.adjustBlocked(false, true));
        assertEquals("ワールドに入ると調整できます", ChatLayoutScreen.adjustBlocked(true, false));
        assertNull(ChatLayoutScreen.adjustBlocked(true, true));
        ChatLayoutScreen layout = (ChatLayoutScreen) SettingsNavigation.navigate(root, "Chat Layout/1");
        ChatShiftScreen screen = layout.shiftSettings();
        assertSame(layout, screen.settingsParent());
        screen.width = 427; screen.height = 240; screen.placeControls();
        try {
            // ログは標準の下端(高さ-28)から80 px上、入力欄は下端にあります。
            assertEquals(240 - 28 - 80, screen.bounds(ChatShiftScreen.LOG)[3]);
            assertArrayEquals(new int[] {2, 226, 425, 238}, screen.bounds(ChatShiftScreen.INPUT));
            assertEquals(ChatShiftScreen.LOG, screen.at(20, 125));
            assertEquals(ChatShiftScreen.INPUT, screen.at(20, 230));
            assertEquals(ChatShiftScreen.NONE, screen.at(20, 200));
            // ドラッグした分だけ動き、もう片方と設定の値は変わりません。
            screen.mouseClicked(20, 230, 0); screen.mouseClickMove(20, 200, 0, 0); screen.mouseMovedOrUp(20, 200, 0);
            assertEquals(30, screen.offset(ChatShiftScreen.INPUT)); assertEquals(80, screen.offset(ChatShiftScreen.LOG));
            assertEquals(0, layout.inputOffset()); assertEquals(0, jp.yellowmqo.clientfeatures.chat.ChatLayout.inputOffsetUp);
            // 適用条件や有効・無効によらず、調整中の値で描きます。
            assertTrue(jp.yellowmqo.clientfeatures.chat.DriverContext.shouldShift());
            assertEquals(240 - 30, jp.yellowmqo.clientfeatures.chat.Hooks.adjustInputHeight(240));
            // 選んだ方を矢印キーで1 pxずつ動かし、Tabで切り替えます。
            screen.nudge(1); assertEquals(31, screen.offset(ChatShiftScreen.INPUT));
            screen.keyTyped('\0', org.lwjgl.input.Keyboard.KEY_TAB); screen.nudge(-1);
            assertEquals(79, screen.offset(ChatShiftScreen.LOG));
            // 画面の外へは出しません。
            screen.move(ChatShiftScreen.LOG, 5000); assertEquals(240 - 48 - 12, screen.offset(ChatShiftScreen.LOG));
            screen.move(ChatShiftScreen.INPUT, -5); assertEquals(0, screen.offset(ChatShiftScreen.INPUT));
        } finally { jp.yellowmqo.clientfeatures.chat.ChatLayout.endPreview(); }
        assertFalse(jp.yellowmqo.clientfeatures.chat.DriverContext.shouldShift());
        // 画面に収まらない保存値は、つかんだだけでは変わりません。
        layout.moveShift(900, 0);
        ChatShiftScreen tall = layout.shiftSettings(); tall.width = 427; tall.height = 240; tall.placeControls();
        int[] bounds = tall.bounds(ChatShiftScreen.LOG);
        tall.mouseClicked(5, bounds[3] - 2, 0); tall.mouseClickMove(5, bounds[3] - 2, 0, 0); tall.mouseMovedOrUp(5, 0, 0);
        assertEquals(900, tall.offset(ChatShiftScreen.LOG));
        // 2つの移動量は1つの行にまとめ、未保存の一覧の移動先と既定値への復元もその行に揃えます。
        layout.moveShift(100, 20);
        String prefix = ChatLayoutScreen.class.getName() + ":";
        assertEquals(ChatLayoutScreen.LOG_OFFSET, PendingChange.of(prefix + ChatLayoutScreen.INPUT_OFFSET + ":0").control);
        assertEquals("Chat Layout > Chat Shift > 入力欄の上移動", PendingChange.of(prefix + ChatLayoutScreen.INPUT_OFFSET + ":0").label);
        layout.resetSetting(ChatLayoutScreen.LOG_OFFSET);
        assertEquals(80, layout.logOffset()); assertEquals(0, layout.inputOffset());
        SettingsSession.cancelChanges();
    }
    @Test public void chatLayoutDraftsKeepTheirDestinationUntilCompletionOrCancellation() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen page = SettingsNavigation.navigate(root, jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE + "/1");
        assertTrue(page instanceof ChatLayoutScreen);
        assertEquals(1, ((ChatLayoutScreen) page).section());
        String prefix = ChatLayoutScreen.class.getName() + ":";
        page.writeDraftValues(Collections.<String, Object>singletonMap(prefix + ChatLayoutScreen.LOG_OFFSET + ":0", 140));
        page.writeDraftValues(Collections.<String, Object>singletonMap(prefix + ChatLayoutScreen.HEADS + ":0", !jp.yellowmqo.clientfeatures.chat.ChatLayout.DEFAULT_HEADS));
        SettingsScreen other = SettingsNavigation.navigate(page, "TitleCanvas/0");
        // 別の画面から戻っても同じ画面を使い、移動先のタブを選びます。
        assertSame(page, SettingsNavigation.navigate(other, jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE + "/0"));
        assertEquals(0, ((ChatLayoutScreen) page).section());
        List<PendingChange> changes = SettingsSession.pendingChanges(page);
        assertEquals(2, changes.size());
        // タブが異なる変更は、移動先を1つに決めません。
        assertNull(PendingChange.sharedDestination(changes));
        assertEquals("Chat Layout/1", PendingChange.of(prefix + ChatLayoutScreen.LOG_OFFSET + ":0").route);
        assertEquals("Chat Layout > Chat Shift > ログの上移動", PendingChange.of(prefix + ChatLayoutScreen.LOG_OFFSET + ":0").label);
        assertEquals("Chat Layout > Player Heads > 有効・無効", PendingChange.of(prefix + ChatLayoutScreen.HEADS + ":0").label);
        assertSame(page, PendingChange.of(prefix + ChatLayoutScreen.HEADS + ":0").destination(root));
        assertEquals(0, ((ChatLayoutScreen) page).section());
        assertEquals(80, jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.completePage(page);
        assertEquals(140, jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp); assertEquals(!jp.yellowmqo.clientfeatures.chat.ChatLayout.DEFAULT_HEADS, jp.yellowmqo.clientfeatures.chat.ChatLayout.heads);
        // 「すべて既定値へ戻す」は開いているタブの項目だけを戻すため、各タブで押します。
        page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(1, SettingsSession.pendingCount(page));
        ((ChatLayoutScreen) page).selectSection(1); page.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(2, SettingsSession.pendingCount(page));
        SettingsSession.cancelChanges();
        assertEquals(80, jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp); assertEquals(jp.yellowmqo.clientfeatures.chat.ChatLayout.DEFAULT_HEADS, jp.yellowmqo.clientfeatures.chat.ChatLayout.heads);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void calculatorColorsAreKeptPerThemeAndShowOnlyTheSelectedTheme() throws Exception {
        jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme = jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DARK;
        SettingsScreen page = SettingsNavigation.navigate(root, UtilitiesScreen.COLOR_ROUTE + "0");
        assertTrue(page instanceof ColorPicker);
        assertEquals("四則演算の色(ダーク)", ((ColorPicker) page).title());
        UtilitiesScreen layout = (UtilitiesScreen) page.settingsParent();
        assertEquals(UtilitiesScreen.CALCULATOR_SECTION, layout.section());
        assertEquals(UtilitiesScreen.COLOR_ROUTE + "0", SettingsNavigation.selection(page));
        String prefix = UtilitiesScreen.class.getName() + ":";
        layout.writeDraftValues(Collections.<String, Object>singletonMap(prefix + UtilitiesScreen.EQUALS_COLOR + ":0", 0x123456));
        PendingChange change = PendingChange.of(prefix + UtilitiesScreen.EQUALS_COLOR + ":0");
        assertEquals(UtilitiesScreen.COLOR_ROUTE + "1", change.route);
        assertEquals("Utilities > Calculator > 「=」の色(ダーク)", change.label);
        // テーマをライトにすると、画面にはライトの2色だけを出します。ダークで変えた色は保持します。
        layout.width = 427; layout.height = 240; layout.initGui();
        layout.writeDraftValues(Collections.<String, Object>singletonMap(prefix + UtilitiesScreen.THEME + ":0", jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.LIGHT));
        layout.initGui();
        List<GuiButton> all = buttons(layout);
        assertTrue(all.stream().anyMatch(button -> button.id == UtilitiesScreen.LIGHT_EQUALS_COLOR));
        assertFalse(all.stream().anyMatch(button -> button.id == UtilitiesScreen.EQUALS_COLOR));
        assertEquals("「=」の色(ライト)", layout.colorSettings(1).title());
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_EQUALS_COLORS[0], jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColors[0]);
        SettingsSession.completePage(layout);
        assertEquals(0x123456, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColors[0]);
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.LIGHT, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme);
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_EQUALS_COLORS[1], jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColor());
        SettingsSession.cancelChanges();
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_EQUALS_COLORS[0], jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColors[0]);
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_THEME, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme);
    }
    @Test public void calculatorThemeIsAFourStepSliderAndEachThemeKeepsItsOwnColors() throws Exception {
        jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme = jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DARK;
        UtilitiesScreen layout = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.CALCULATOR_ROUTE);
        layout.width = 427; layout.height = 240; layout.initGui();
        GuiButton theme = buttons(layout).stream().filter(button -> button.id == UtilitiesScreen.THEME).findFirst().get();
        assertTrue(theme instanceof cpw.mods.fml.client.config.GuiSlider);
        assertEquals("テーマ: ダーク", theme.displayString);
        assertEquals(2, ((cpw.mods.fml.client.config.GuiSlider) theme).getValueInt());
        // 段階が少ないため、テーマのスライダーには±ボタンを付けません。
        assertFalse(buttons(layout).stream().anyMatch(button -> button instanceof SettingsScreen.SliderStepButton && ((SettingsScreen.SliderStepButton) button).slider == theme));
        // 4つのテーマの色はそれぞれ別の設定で、未保存の一覧にもテーマ名で出します。
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        String prefix = UtilitiesScreen.class.getName() + ":";
        for (int each = 0; each < jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.THEMES; each++) for (int index = 0; index < 2; index++) {
            int id = UtilitiesScreen.colorId(each, index);
            assertTrue(ids.add(id));
            assertEquals(each, UtilitiesScreen.themeOfColor(id)); assertEquals(index, UtilitiesScreen.colorIndexOf(id));
            assertTrue(PendingChange.of(prefix + id + ":0").label.endsWith("(" + jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.THEME_NAMES[each] + ")"));
        }
        layout.writeDraftValues(Collections.<String, Object>singletonMap(prefix + UtilitiesScreen.MIDNIGHT_EQUALS_COLOR + ":0", 0x224433));
        layout.writeDraftValues(Collections.<String, Object>singletonMap(prefix + UtilitiesScreen.THEME + ":0", jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.MIDNIGHT));
        layout.initGui();
        assertTrue(buttons(layout).stream().anyMatch(button -> button.id == UtilitiesScreen.MIDNIGHT_EQUALS_COLOR));
        assertFalse(buttons(layout).stream().anyMatch(button -> button.id == UtilitiesScreen.EQUALS_COLOR));
        assertEquals("「=」の色(ミッドナイト)", layout.colorSettings(1).title());
        SettingsSession.completePage(layout);
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.MIDNIGHT, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme);
        assertEquals(0x224433, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColor());
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_EQUALS_COLORS[0], jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.equalsColors[0]);
        SettingsSession.cancelChanges();
        assertEquals(jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.DEFAULT_THEME, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.theme);
    }
    @Test public void calculatorPositionIsDraggedInAPreviewAndKeptAsOneDraft() throws Exception {
        jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.left = 0; jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.up = 0;
        UtilitiesScreen layout = (UtilitiesScreen) SettingsNavigation.navigate(root, UtilitiesScreen.CALCULATOR_ROUTE);
        CalculatorPositionScreen position = layout.positionSettings();
        // 位置の画面は設定画面の外に全画面で開き、親はUtilitiesの画面です。
        assertSame(layout, position.settingsParent());
        assertEquals(UtilitiesScreen.CALCULATOR_SECTION, layout.section());
        position.width = 427; position.height = 240;
        // 画面に収まる範囲だけ動かします。
        position.moveTo(120, -10);
        assertEquals(120, layout.positionLeft()); assertEquals(-10, layout.positionUp());
        position.moveTo(5000, 5000);
        int[] range = jp.yellowmqo.clientfeatures.calculator.ChatCalculator.movableRange(427, 240);
        assertEquals(range[0], layout.positionLeft()); assertEquals(range[2], layout.positionUp());
        position.moveTo(120, -10);
        String key = UtilitiesScreen.class.getName() + ":" + UtilitiesScreen.POSITION + ":0";
        assertTrue(layout.draftValues().containsKey(key) || SettingsSession.pendingCount(layout) > 0);
        PendingChange change = PendingChange.of(key);
        assertEquals(UtilitiesScreen.CALCULATOR_ROUTE, change.route);
        assertEquals("Utilities > Calculator > 位置", change.label);
        assertEquals(0, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.left);
        SettingsSession.completePage(layout);
        assertEquals(120, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.left); assertEquals(-10, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.up);
        // 既定値への復元は、左と上の両方を戻します。
        layout.resetSetting(UtilitiesScreen.POSITION);
        assertEquals(0, layout.positionLeft()); assertEquals(0, layout.positionUp());
        SettingsSession.cancelChanges();
        assertEquals(0, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.left); assertEquals(0, jp.yellowmqo.clientfeatures.calculator.CalculatorSettings.up);
    }
    @Test public void shiftDragSnapsToTheNearestOfEightDirections() {
        assertArrayEquals(new int[] {7, 3}, CalculatorPositionScreen.snap(7, 3, false));
        assertArrayEquals(new int[] {20, 0}, CalculatorPositionScreen.snap(20, 4, true));
        assertArrayEquals(new int[] {0, -15}, CalculatorPositionScreen.snap(-3, -15, true));
        assertArrayEquals(new int[] {10, 10}, CalculatorPositionScreen.snap(12, 8, true));
        assertArrayEquals(new int[] {-9, 9}, CalculatorPositionScreen.snap(-10, 8, true));
        assertArrayEquals(new int[] {0, 0}, CalculatorPositionScreen.snap(0, 0, true));
    }
    @Test public void packedCalculatorPositionRoundTripsNegativeValues() {
        for (int left : new int[] {0, 1, 999, 1000}) for (int up : new int[] {-500, -1, 0, 1, 500}) {
            int packed = UtilitiesScreen.packPosition(left, up);
            assertEquals(left, UtilitiesScreen.unpackLeft(packed)); assertEquals(up, UtilitiesScreen.unpackUp(packed));
        }
    }
    @Test public void titleTabsHoldDraftsAndCommitTogether() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen title = SettingsNavigation.navigate(root, "TitleCanvas/0");
        String prefix = TitleSettingsScreen.class.getName() + ":";
        String skin = prefix + TitleSettingsScreen.SKIN_SCALE + ":0";
        String panorama = prefix + TitleSettingsScreen.PANORAMA_ENABLED + ":0";
        title.writeDraftValues(Collections.<String, Object>singletonMap(skin, 120));
        assertSame(title, SettingsNavigation.navigate(title, "TitleCanvas/1"));
        title.writeDraftValues(Collections.<String, Object>singletonMap(panorama, false));
        assertEquals(120, title.draftValues().get(skin));
        assertEquals(2, SettingsSession.pendingCount(title));
        assertEquals("TitleCanvas/0", SettingsNavigation.selection(PendingChange.of(skin).destination(root)));
        assertEquals(SkinSettings.DEFAULT_SCALE, SkinSettings.scale);
        assertTrue(TitleSettings.enabled);
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.applyChanges(title);
        assertEquals(120, SkinSettings.scale);
        assertFalse(TitleSettings.enabled);
        UnifiedConfig.initialize(file);
        assertEquals("120", UnifiedConfig.snapshot().getProperty("titlecanvas.skin.scale"));
        assertEquals("false", UnifiedConfig.snapshot().getProperty("titlecanvas.background.enabled"));
    }
    @Test public void togglingEveryFeatureAfterNavigationStillAppearsInTheWarning() throws Exception {
        SettingsSession.begin(root); TitleSettingsScreen title = new TitleSettingsScreen(root); SettingsSession.retain(title);
        for (int index = 0; index < FeatureRegistry.all().size(); index++) {
            boolean original = FeatureRegistry.all().get(index).enabled();
            root.actionPerformed(new GuiButton(index * 2, 0, 0, "有効・無効"));
            assertEquals(!original, FeatureRegistry.all().get(index).enabled());
            assertEquals(1, SettingsSession.pendingCount(root));
            SettingsSession.discardPending(root, SettingsSession.pendingChanges(root));
            assertEquals(0, SettingsSession.pendingCount(root)); assertEquals(original, FeatureRegistry.all().get(index).enabled());
        }
    }
    @Test public void leavingAParentNormallyRemovesItsRetainedDescendants() throws Exception {
        SettingsSession.begin(root); StartupSettings parent = new StartupSettings(root);
        ColorPicker completed = parent.colorSettings(0, false); color(completed, 0x123456); SettingsSession.completePage(completed);
        ColorPicker pending = parent.colorSettings(1, false); color(pending, 0x654321); SettingsSession.retain(pending);
        SettingsSession.discardRetained(parent);
        assertNull(SettingsSession.cached("DawnCanvas")); assertNull(SettingsSession.cached("DawnCanvas/color/1"));
        assertEquals(0, SettingsSession.pendingCount(root)); SettingsSession.applyChanges(root);
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals(Theme.defaults()[1], Theme.snapshot().color(1));
    }
    @Test public void retainedLogoPreviewFollowsParentResetAndRestore() throws Exception {
        Theme.save(true, Theme.defaults(), new Appearance("logo.png", "forge.png", Appearance.defaults().memory()));
        SettingsSession.begin(root); StartupSettings parent = new StartupSettings(root); parent.width = 427; parent.height = 296;
        AppearanceSettings logo = parent.logoSettings(); ImagePreviewScreen preview = logo.previewSettings(); SettingsSession.retain(preview);
        parent.resetSetting(3);
        assertArrayEquals(new String[] {"", ""}, (String[]) field(ImagePreviewScreen.class, "paths").get(preview));
        parent.restoreSettings();
        assertArrayEquals(new String[] {"logo.png", "forge.png"}, (String[]) field(ImagePreviewScreen.class, "paths").get(preview));
        assertEquals(0, SettingsSession.pendingCount(root));
    }
    @Test public void discardAppliedFrameValuesKeepsItsCompletedColor() throws Exception {
        SettingsSession.begin(root); GuiFrameScopeConfig frame = new GuiFrameScopeConfig(root, () -> {});
        ColorPicker completed = frame.colorSettings(true); color(completed, 0x40123456); SettingsSession.completePage(completed);
        Map<String, Object> values = new LinkedHashMap<String, Object>(); values.put(frame.getClass().getName() + ":2:0", 42);
        ((SettingsScreen) frame).writeDraftValues(values); frame.applyDraft(); SettingsSession.retain(frame);
        assertEquals(1, SettingsSession.pendingCount(root)); assertEquals(42, FrameScopeConfig.offsetX);
        SettingsSession.discardPending(root, SettingsSession.pendingChanges(root));
        assertEquals(0, SettingsSession.pendingCount(root)); assertEquals(4, FrameScopeConfig.offsetX);
        assertEquals(0x40123456, FrameScopeConfig.backgroundColor); assertFalse(frame.settingStates.dirty());
    }
}
