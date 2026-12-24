package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.nio.file.Files;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.*;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import jp.yellowmqo.clientfeatures.skin.*;
import jp.yellowmqo.clientfeatures.title.*;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SettingsNavigationTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private Object originalLocale;
    @Before public void initialize() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file);
        SkinSettings.load(); TitleSettings.load(); jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load();
        jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.load();
        java.lang.reflect.Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true);
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
    }
    @After public void cleanup() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        java.lang.reflect.Field locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); locale.setAccessible(true); locale.set(null, originalLocale);
    }
    private SettingsNavigation.Entry entry(String key) {
        for (SettingsNavigation.Entry entry : new SettingsNavigation().allEntries()) if (entry.key.equals(key)) return entry;
        throw new AssertionError(key);
    }
    @Test public void opensEveryDestinationWithTheExpectedParentAndSelection() throws Exception {
        GuiScreen external = new GuiScreen(); FeatureScreen root = new FeatureScreen(external); SettingsSession.begin(root);
        for (String key : Arrays.asList("DawnCanvas", "DawnCanvas/logo", "DawnCanvas/logo/preview", "DawnCanvas/color/0", "DawnCanvas/memory/2",
                "FrameScope/0", "FrameScope/0/text", "FrameScope/0/background", "FrameScope/2",
                "RTM Tools/0", "RTM Tools/1", "RTM Tools/2", "Chat Layout/0", "Chat Layout/1", "Utilities/calculator", "Utilities/calculator/color/0", "Utilities/calculator/color/1",
                "Utilities/general", "Utilities/brightnessBoost", "TitleCanvas/0", "TitleCanvas/1")) {
            SettingsScreen destination = SettingsNavigation.navigate(root, entry(key));
            assertEquals(key, SettingsNavigation.selection(destination));
            GuiScreen parent = destination;
            while (parent instanceof SettingsScreen) parent = ((SettingsScreen) parent).settingsParent();
            assertSame(external, parent);
        }
        assertTrue(SettingsNavigation.navigate(root, entry("TitleCanvas/1")) instanceof TitleSettingsScreen);
    }
    @Test public void navigatingStagesChildChangesWithoutWritingAndGlobalCancelRestoresThem() throws Exception {
        byte[] original = Files.readAllBytes(file.toPath());
        StartupSettings startup = new StartupSettings(new FeatureScreen(null));
        ColorPicker picker = new ColorPicker(startup, "背景", 0x123456, color -> {
            try {
                java.lang.reflect.Field field = StartupSettings.class.getDeclaredField("draft"); field.setAccessible(true);
                ((int[]) field.get(startup))[0] = color;
            } catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
        });
        SettingsSession.begin(picker);
        SettingsScreen next = SettingsNavigation.navigate(picker, entry("RTM Tools"));
        assertEquals("RTM Tools/0", SettingsNavigation.selection(next));
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        SettingsSession.cancelChanges();
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void invalidDraftPreventsNavigationBeforeAnyPageIsApplied() throws Exception {
        final List<String> applied = new ArrayList<String>();
        SettingsScreen invalid = new SettingsScreen() {
            @Override public GuiScreen settingsParent() { return new FeatureScreen(null); }
            @Override public void validateDraft() { throw new IllegalStateException("入力を確認してください"); }
            @Override public void applyDraft() { applied.add("適用"); }
        };
        SettingsSession.begin(invalid);
        try { SettingsNavigation.navigate(invalid, entry("RTM Tools")); fail(); }
        catch (IllegalStateException expected) { assertTrue(applied.isEmpty()); }
    }
    @Test public void colorDraftSurvivesNavigationAndIsOnlyAppliedWhenTheSessionIsSaved() throws Exception {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        ColorPicker picker = (ColorPicker) SettingsNavigation.navigate(root, entry("DawnCanvas/color/0"));
        java.lang.reflect.Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        byte[] original = Files.readAllBytes(file.toPath());
        SettingsScreen chat = SettingsNavigation.navigate(picker, entry("RTM Tools"));
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
        assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertSame(picker, SettingsNavigation.navigate(chat, entry("DawnCanvas/color/0")));
        assertTrue(picker.settingStates.dirty());
        SettingsSession.applyChanges(chat);
        assertEquals(0x123456, Theme.snapshot().color(0));
        assertEquals("0x123456", UnifiedConfig.snapshot().getProperty("dawncanvas.background"));
    }
    @Test public void multipleColorDraftsAreSavedFromAnotherFeatureWithoutApplyingOnNavigation() throws Exception {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        java.lang.reflect.Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true);
        ColorPicker background = (ColorPicker) SettingsNavigation.navigate(root, entry("DawnCanvas/color/0")); color.setInt(background, 0x123456);
        ColorPicker text = (ColorPicker) SettingsNavigation.navigate(background, entry("DawnCanvas/color/1")); color.setInt(text, 0x654321);
        assertSame(background.settingsParent(), text.settingsParent());
        SettingsScreen other = SettingsNavigation.navigate(text, entry("TitleCanvas"));
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0)); assertEquals(Theme.defaults()[1], Theme.snapshot().color(1));
        SettingsSession.applyChanges(other);
        assertEquals(0x123456, Theme.snapshot().color(0)); assertEquals(0x654321, Theme.snapshot().color(1));
    }
    @Test public void startupColorIsShownOnTheParentWhileBothDraftsStayDirty() throws Exception {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        // 親の画面に個別の色が出るのは、テーマがカスタムのときです。
        ColorPicker picker = (ColorPicker) SettingsNavigation.navigate(root, entry("DawnCanvas/color/0"));
        java.lang.reflect.Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, 0x123456);
        StartupSettings parent = (StartupSettings) SettingsNavigation.navigate(picker, entry("DawnCanvas"));
        parent.writeDraftValues(Collections.<String, Object>singletonMap(StartupSettings.class.getName() + ":" + StartupSettings.THEME + ":0", jp.yellowmqo.clientfeatures.core.BaseTheme.CUSTOM));
        assertSame(picker.settingsParent(), parent); assertTrue(parent.settingStates.dirty()); assertTrue(picker.settingStates.dirty());
        parent.width = 427; parent.height = 296; parent.initGui();
        java.lang.reflect.Field buttons = GuiScreen.class.getDeclaredField("buttonList"); buttons.setAccessible(true);
        boolean shown = false;
        for (Object object : (List<?>) buttons.get(parent)) {
            net.minecraft.client.gui.GuiButton button = (net.minecraft.client.gui.GuiButton) object;
            if (button.id == 10) shown = button.displayString.contains("123456");
        }
        assertTrue(shown); assertSame(picker, parent.colorSettings(0, false));
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
    }
    @Test public void frameScopeColorRemainsDirtyWhenReopenedFromItsParent() throws Exception {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        for (String key : Arrays.asList("FrameScope/0/text", "FrameScope/0/background")) {
            ColorPicker picker = (ColorPicker) SettingsNavigation.navigate(root, entry(key));
            java.lang.reflect.Field color = ColorPicker.class.getDeclaredField("color"); color.setAccessible(true); color.setInt(picker, key.endsWith("text") ? 0x123456 : 0x40123456);
            GuiFrameScopeConfig parent = (GuiFrameScopeConfig) SettingsNavigation.navigate(picker, entry("FrameScope/0"));
            assertSame(picker.settingsParent(), parent); assertTrue(picker.settingStates.dirty());
            parent.width = 427; parent.height = 296; parent.initGui();
            java.lang.reflect.Field buttons = GuiScreen.class.getDeclaredField("buttonList"); buttons.setAccessible(true);
            boolean shown = false;
            for (Object object : (List<?>) buttons.get(parent)) {
                net.minecraft.client.gui.GuiButton button = (net.minecraft.client.gui.GuiButton) object;
                if (button.id == (key.endsWith("text") ? 6 : 7)) shown = button.displayString.contains("123456");
                if (button.id == 201) assertTrue(button.enabled);
            }
            assertTrue(shown); assertSame(picker, SettingsNavigation.navigate(parent, entry(key)));
            assertSame(picker, parent.colorSettings(key.endsWith("background")));
        }
        assertEquals(0xFFFFFF, jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.textColor);
    }
    @Test public void frameScopeSectionLinksKeepTheSameDraftWithoutApplying() throws Exception {
        final int[] applied = {0};
        GuiFrameScopeConfig frame = new GuiFrameScopeConfig(new FeatureScreen(null), () -> applied[0]++);
        SettingsSession.begin(frame);
        assertSame(frame, SettingsNavigation.navigate(frame, entry("FrameScope/2")));
        assertEquals(2, frame.navigationSection()); assertEquals(0, applied[0]);
        assertSame(frame, SettingsNavigation.navigate(frame, entry("FrameScope/0")));
        assertEquals(0, frame.navigationSection()); assertEquals(0, applied[0]);
    }
    @Test public void sessionSharesTreeStateAcrossScreens() {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        assertSame(SettingsSession.navigation(root), SettingsSession.navigation(new StartupSettings(root)));
    }
    @Test public void viewportKeepsTheWindowCenterAndOriginalInputCoordinates() {
        for (int width : new int[] {320, 427, 640, 1280}) for (int height : new int[] {240, 480, 720}) {
            SettingsViewport viewport = new SettingsViewport(width, height);
            assertEquals(width, viewport.contentWidth); assertEquals(height - 24, viewport.contentHeight);
            assertEquals(1, viewport.scale, 0); assertEquals(width / 2, viewport.contentX(width / 2));
            assertEquals(height / 2, viewport.contentY(height / 2));
            if (!viewport.compactNavigation()) assertTrue(viewport.sidebarWidth + 12 <= (width - SettingsViewport.panelWidth(width)) / 2);
            else assertEquals(0, viewport.sidebarWidth);
        }
    }
    @Test public void previewClipKeepsTheOriginalScreenCoordinates() {
        for (int width : new int[] {320, 427, 640}) {
            SettingsViewport viewport = new SettingsViewport(width, 240);
            int[] bounds = viewport.screenBounds(15, 130, 310, 40);
            assertArrayEquals(new int[] {15, 130, 310, 40}, bounds);
        }
    }
    @Test public void footerIconsKeepTheirSizeAndScreenMarginsWithAScaledContentPane() throws Exception {
        for (int width : new int[] {320, 427, 640}) {
            SettingsViewport viewport = new SettingsViewport(width, 240);
            FeatureScreen screen = new FeatureScreen(null); screen.width = viewport.contentWidth; screen.height = viewport.contentHeight;
            java.lang.reflect.Field field = SettingsScreen.class.getDeclaredField("viewport"); field.setAccessible(true); field.set(screen, viewport);
            screen.initGui(); screen.layoutGlobalActions();
            for (String name : new String[] {"cancelAll", "applyAll"}) {
                field = SettingsScreen.class.getDeclaredField(name); field.setAccessible(true);
                net.minecraft.client.gui.GuiButton button = (net.minecraft.client.gui.GuiButton) field.get(screen);
                assertEquals(20, button.width); assertEquals(20, button.height); assertEquals(width - 28, button.xPosition);
                assertEquals(name.equals("cancelAll") ? 188 : 212, button.yPosition);
            }
        }
    }
    @Test public void hierarchyMatchesScreensOpenedByTheMainControls() throws Exception {
        FeatureScreen root = new FeatureScreen(null); SettingsSession.begin(root);
        StartupSettings startup = new StartupSettings(root);
        assertEquals(entry("DawnCanvas/logo").key, SettingsNavigation.selection(startup.logoSettings()));
        for (int i = 0; i < 5; i++) assertEquals(entry("DawnCanvas/color/" + i).key, SettingsNavigation.selection(startup.colorSettings(i, false)));
        for (int i = 0; i < 3; i++) assertEquals(entry("DawnCanvas/memory/" + i).key, SettingsNavigation.selection(startup.colorSettings(i, true)));
        assertEquals(entry("DawnCanvas/logo/preview").key, SettingsNavigation.selection(startup.logoSettings().previewSettings()));
        GuiFrameScopeConfig frame = new GuiFrameScopeConfig(root, () -> {});
        assertEquals(entry("FrameScope/0/text").key, SettingsNavigation.selection(frame.colorSettings(false)));
        assertEquals(entry("FrameScope/0/background").key, SettingsNavigation.selection(frame.colorSettings(true)));
        for (String key : Arrays.asList("DawnCanvas/logo/preview", "DawnCanvas/color/0", "DawnCanvas/memory/2", "FrameScope/0/text", "FrameScope/0/background")) {
            SettingsScreen target = SettingsNavigation.navigate(root, entry(key));
            assertEquals(entry(key).parent, SettingsNavigation.selection((SettingsScreen) target.settingsParent()));
        }
        SettingsScreen logo = SettingsNavigation.navigate(root, entry("DawnCanvas/logo"));
        assertTrue(logo instanceof StartupSettings);
        assertSame(root, logo.settingsParent());
        assertEquals("DawnCanvas/logo", SettingsNavigation.selection(logo));
        assertSame(logo, SettingsNavigation.navigate(logo, entry("DawnCanvas")));
        assertSame(root, SettingsNavigation.navigate(root, entry("TitleCanvas/0")).settingsParent());
        assertSame(root, SettingsNavigation.navigate(root, entry("RTM Tools/1")).settingsParent());
    }
    @Test public void frameScopeColorNavigationKeepsTheUnappliedParentDraft() throws Exception {
        final int[] applied = {0}; GuiFrameScopeConfig frame = new GuiFrameScopeConfig(new FeatureScreen(null), () -> applied[0]++);
        SettingsSession.begin(frame);
        SettingsScreen picker = SettingsNavigation.navigate(frame, entry("FrameScope/0/text"));
        assertTrue(picker instanceof ColorPicker); assertSame(frame, picker.settingsParent()); assertEquals(0, applied[0]);
    }
    @Test public void overviewInitiallyShowsEveryFeatureWithoutArtificialColorCategory() {
        List<SettingsNavigation.Entry> entries = new SettingsNavigation().entries();
        assertEquals(FeatureRegistry.all().size() + 2, entries.size()); assertEquals(GeneralSettingsScreen.ROUTE, entries.get(1).key);
        for (int i = 0; i < FeatureRegistry.all().size(); i++) assertEquals(FeatureRegistry.all().get(i).title(), entries.get(i + 2).key);
        for (SettingsNavigation.Entry item : new SettingsNavigation().allEntries()) assertFalse(item.key.equals("DawnCanvas/0"));
    }
    @Test public void routeFollowsActualParentsIncludingTheOverview() {
        SettingsNavigation navigation = new SettingsNavigation();
        assertEquals(new HashSet<String>(Arrays.asList("overview", "Mini F3", "FrameScope", "FrameScope/0", "FrameScope/0/text")), navigation.route("FrameScope/0/text"));
        assertEquals(new HashSet<String>(Arrays.asList("overview", "DawnCanvas", "DawnCanvas/logo", "DawnCanvas/logo/preview")), navigation.route("DawnCanvas/logo/preview"));
        assertEquals(new HashSet<String>(Arrays.asList("overview", "DawnCanvas", "DawnCanvas/color/0")), navigation.route("DawnCanvas/color/0"));
    }
    @Test public void changingTheFocusedFeatureOpensItsRouteAndClosesOtherFeatures() {
        SettingsNavigation navigation = new SettingsNavigation(); navigation.focusSelection("FrameScope/0/text");
        assertTrue(keys(navigation).containsAll(Arrays.asList("FrameScope/0/text", "FrameScope/0/background", "FrameScope/2")));
        assertFalse(keys(navigation).contains("FrameScope/1"));
        assertFalse(keys(navigation).contains("DawnCanvas/logo"));
        navigation.focusSelection("DawnCanvas/logo/preview");
        assertTrue(keys(navigation).contains("DawnCanvas/logo/preview")); assertFalse(keys(navigation).contains("FrameScope/0"));
        navigation.focusSelection("RTM Tools");
        assertTrue(keys(navigation).containsAll(Arrays.asList("RTM Tools/0", "RTM Tools/1", "RTM Tools/2")));
        assertEquals(FeatureRegistry.all().size() + 5, navigation.entries().size());
    }
    @Test public void manuallyOpeningAnotherFeatureKeepsOnlyThatFeatureExpanded() {
        SettingsNavigation navigation = new SettingsNavigation(); navigation.focusSelection("FrameScope/0/text");
        navigation.toggleBranch(entry("TitleCanvas"));
        assertTrue(keys(navigation).contains("TitleCanvas/0")); assertFalse(keys(navigation).contains("FrameScope/0"));
        navigation.toggleBranch(entry("TitleCanvas")); assertFalse(keys(navigation).contains("TitleCanvas/0"));
    }
    @Test public void treeConnectorsContinuePastDescendantsButStopAtTheLastSibling() {
        SettingsNavigation navigation = new SettingsNavigation(); navigation.focusSelection("FrameScope/0/text");
        List<SettingsNavigation.Entry> visible = navigation.entries(); List<String> keys = keys(navigation);
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("FrameScope")));
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("FrameScope/0")));
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("FrameScope/0/text")));
        assertFalse(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("FrameScope/0/background")));
        assertFalse(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("FrameScope/2")));
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("TitleCanvas")));
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf("Camera")));
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf(KeyboardSettings.TITLE)));
        // 機能は名前順に並ぶため、最後の兄弟はXaero Toolsです。
        assertTrue(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf(jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE)));
        assertFalse(SettingsNavigation.hasFollowingSibling(visible, keys.indexOf(jp.yellowmqo.clientfeatures.core.XaeroTools.TITLE)));
    }
    private static List<String> keys(SettingsNavigation navigation) {
        List<String> keys = new ArrayList<String>(); for (SettingsNavigation.Entry entry : navigation.entries()) keys.add(entry.key); return keys;
    }
    @Test public void unselectedSideBranchDoesNotInterruptTheHighlightedTrunk() {
        int trunk = 0xFFA0A0A0, branch = 0xFF606060;
        int[][] segments = SettingsNavigation.cornerSegments(20, 10, 27, 19, trunk, branch);
        for (int y = 10; y <= 19; y++) assertEquals("分岐の交点でも幹の色を維持します", trunk, paintedColor(segments, 20, y));
        for (int x = 21; x < 27; x++) assertEquals(branch, paintedColor(segments, x, 19));
        assertEquals(segments[0][2], segments[1][0]);
    }
    private static int paintedColor(int[][] segments, int x, int y) {
        int color = 0;
        for (int[] segment : segments) if (x >= segment[0] && x < segment[2] && y >= segment[1] && y < segment[3]) color = segment[4];
        return color;
    }
    @Test public void treeBackgroundLeavesMarginsAndStaysOutsideTheCenteredControls() {
        for (int width : new int[] {320, 427, 640, 1280}) {
            SettingsViewport viewport = new SettingsViewport(width, 240); int[] bounds = SettingsNavigation.panelBounds(viewport);
            assertEquals(8, bounds[0]); assertEquals(232, bounds[3]);
            assertTrue(bounds[2] > bounds[0]); assertTrue(bounds[2] <= width - 8);
            if (!viewport.compactNavigation()) { assertEquals(8, bounds[1]); assertTrue(bounds[2] < (width - SettingsViewport.panelWidth(width)) / 2); }
            else assertEquals(36, bounds[1]);
        }
    }
    @Test public void hamburgerButtonUsesTheCompleteTwentyPixelTextureAndHitArea() throws Exception {
        SettingsNavigation navigation = new SettingsNavigation();
        java.lang.reflect.Field field = SettingsNavigation.class.getDeclaredField("menuButton"); field.setAccessible(true);
        net.minecraft.client.gui.GuiButton button = (net.minecraft.client.gui.GuiButton) field.get(navigation);
        assertEquals(20, button.width); assertEquals(20, button.height); assertEquals("", button.displayString);
        SettingsViewport viewport = new SettingsViewport(320, 240);
        assertTrue(navigation.contains(viewport, button.xPosition, button.yPosition));
        assertTrue(navigation.contains(viewport, button.xPosition + 19, button.yPosition + 19));
        assertFalse(navigation.contains(viewport, button.xPosition + 20, button.yPosition + 20));
    }
}
