package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.*;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SettingsSessionTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void mouseCoordinatesIncludeGlobalFooterAtDifferentScales() {
        assertEquals(239, SettingsScreen.mouseY(0, 480, 216));
        assertEquals(0, SettingsScreen.mouseY(479, 480, 216));
        assertEquals(230, SettingsScreen.mouseY(18, 480, 216));
        assertEquals(719, SettingsScreen.mouseY(0, 1440, 696));
    }
    private static final class Draft extends SettingsScreen {
        private final SettingsScreen parent;
        private final List<String> order;
        private final String name;
        boolean valid = true;
        Draft(SettingsScreen parent, List<String> order, String name) { this.parent = parent; this.order = order; this.name = name; }
        @Override public GuiScreen settingsParent() { return parent; }
        @Override public void validateDraft() { if (!valid) throw new IllegalStateException("入力が不正です"); }
        @Override public void applyDraft() { order.add(name); }
    }
    @Test public void validatesEveryPageBeforeApplyingAndPropagatesChildBeforeParent() throws Exception {
        List<String> order = new ArrayList<String>(); Draft root = new Draft(null, order, "共通"), middle = new Draft(root, order, "配色"), child = new Draft(middle, order, "色選択");
        middle.valid = false;
        try { SettingsSession.applyChain(child); fail(); } catch (IllegalStateException expected) { }
        assertTrue(order.isEmpty()); middle.valid = true; SettingsSession.applyChain(child);
        assertEquals(Arrays.asList("色選択", "配色", "共通"), order);
    }
    @Test public void greenFromColorPickerAppliesItsDraftToStartupParent() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties"));
        StartupSettings parent = new StartupSettings(new FeatureScreen(null));
        Field draft = StartupSettings.class.getDeclaredField("draft"); draft.setAccessible(true);
        ColorPicker picker = new ColorPicker(parent, "背景", 0x123456, color -> ((int[]) get(draft, parent))[0] = color);
        SettingsSession.begin(parent);
        try {
            SettingsSession.applyChanges(picker); assertEquals(0x123456, Theme.snapshot().color(0));
            assertFalse(UnifiedConfig.editing()); assertEquals("0x123456", UnifiedConfig.snapshot().getProperty("dawncanvas.background"));
        } finally { if (UnifiedConfig.editing()) SettingsSession.cancelChanges(); }
    }
    @Test public void cancellingSessionRestoresRuntimeSettingsAndLeavesFileUntouched() throws Exception {
        File file = new File(temporary.getRoot(), "config/clientfeatures.properties"); Theme.initialize(file);
        jp.yellowmqo.clientfeatures.skin.SkinSettings.load(); jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        jp.yellowmqo.clientfeatures.chat.ChatLayout.load(); jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load(); jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig.load();
        byte[] original = java.nio.file.Files.readAllBytes(file.toPath());
        SettingsSession.begin(new FeatureScreen(null));
        try {
            jp.yellowmqo.clientfeatures.skin.SkinSettings.scale = 150; jp.yellowmqo.clientfeatures.skin.SkinSettings.save();
            jp.yellowmqo.clientfeatures.title.TitleSettings.blur = 3.3; jp.yellowmqo.clientfeatures.title.TitleSettings.save();
            jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp = 300; jp.yellowmqo.clientfeatures.chat.ChatLayout.save();
            Theme.save(true, new int[] {1,2,3,4,5});
            assertArrayEquals(original, java.nio.file.Files.readAllBytes(file.toPath()));
            SettingsSession.cancelChanges();
            assertEquals(jp.yellowmqo.clientfeatures.skin.SkinSettings.DEFAULT_SCALE, jp.yellowmqo.clientfeatures.skin.SkinSettings.scale);
            assertEquals(0, jp.yellowmqo.clientfeatures.title.TitleSettings.blur, 0);
            assertEquals(80, jp.yellowmqo.clientfeatures.chat.ChatLayout.offsetUp);
            assertFalse(Theme.snapshot().enabled); assertArrayEquals(Theme.defaults(), Theme.snapshot().colors());
            assertArrayEquals(original, java.nio.file.Files.readAllBytes(file.toPath())); assertFalse(UnifiedConfig.editing());
        } finally { if (UnifiedConfig.editing()) SettingsSession.cancelChanges(); }
    }
    private static Object get(Field field, Object instance) { try { return field.get(instance); } catch (IllegalAccessException exception) { throw new AssertionError(exception); } }
    @Test public void globalActionsAreSquareIconOnlyButtonsInBottomRightColumn() throws Exception {
        for (int width : new int[] {320, 427, 640}) for (int contentHeight : new int[] {216, 296, 456}) {
            Draft screen = new Draft(null, new ArrayList<String>(), "設定"); screen.width = width; screen.height = contentHeight; screen.layoutGlobalActions();
            Field redField = SettingsScreen.class.getDeclaredField("cancelAll"), greenField = SettingsScreen.class.getDeclaredField("applyAll");
            redField.setAccessible(true); greenField.setAccessible(true);
            GuiButton red = (GuiButton) redField.get(screen), green = (GuiButton) greenField.get(screen);
            for (GuiButton button : new GuiButton[] {red, green}) {
                assertEquals(20, button.width); assertEquals(20, button.height); assertEquals("", button.displayString);
                assertTrue(button.yPosition >= contentHeight - 28); assertTrue(button.yPosition + button.height <= contentHeight + 16);
                assertTrue(button.xPosition >= 0 && button.xPosition + button.width <= width - 8);
            }
            assertEquals(red.xPosition, green.xPosition);
            assertEquals(contentHeight - 28, red.yPosition); assertEquals(contentHeight - 4, green.yPosition);
            assertTrue(red.yPosition + red.height < green.yPosition);
        }
    }
    @Test public void smallScreenLayoutsReserveRoomForFooterIcons() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "config/settings.properties"));
        StartupSettings startup = new StartupSettings(null); startup.width = 320; startup.height = 216; startup.initGui();
        startup.layoutGlobalActions();
        Field buttons = GuiScreen.class.getDeclaredField("buttonList"); buttons.setAccessible(true);
        @SuppressWarnings("unchecked") List<GuiButton> controls = (List<GuiButton>) buttons.get(startup);
        // スクロールして隠れた行は、表示も操作もされません。
        controls.removeIf(button -> !button.visible);
        for (GuiButton a : controls) {
            assertTrue(a.yPosition + a.height <= 216);
            if (a.yPosition + a.height > 192) assertTrue(a.xPosition + a.width <= 288);
            for (GuiButton b : controls) if (a != b) assertFalse(a.xPosition < b.xPosition + b.width && a.xPosition + a.width > b.xPosition && a.yPosition < b.yPosition + b.height && a.yPosition + a.height > b.yPosition);
        }
    }
    @Test public void tooltipStaysLeftOfBothButtonsIncludingItsBorder() {
        for (int width : new int[] {320, 427, 640}) for (int textWidth : new int[] {80, 160, width - 48}) {
            int anchor = SettingsScreen.tooltipAnchorX(width, textWidth);
            int left = anchor + 12 - 3, right = anchor + 12 + textWidth + 3;
            assertTrue(left >= 0); assertTrue(right < width - 24);
        }
    }
    @Test public void cancellingPreservesLoadedPanoramaAndAvoidsReloadingOriginalBackground() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties"));
        jp.yellowmqo.clientfeatures.title.TitleSettings.load();
        jp.yellowmqo.clientfeatures.title.TitleSettings.panorama = "26.3"; jp.yellowmqo.clientfeatures.title.TitleSettings.save();
        Field panoramaField = jp.yellowmqo.clientfeatures.title.TitleBackground.class.getDeclaredField("PANORAMA"); panoramaField.setAccessible(true);
        Object panorama = panoramaField.get(null);
        Field version = panorama.getClass().getDeclaredField("version"), blur = panorama.getClass().getDeclaredField("blur"), textures = panorama.getClass().getDeclaredField("textures");
        Field paths = jp.yellowmqo.clientfeatures.title.TitleBackground.class.getDeclaredField("activePaths");
        for (Field field : new Field[] {version, blur, textures, paths}) field.setAccessible(true);
        Object oldVersion = version.get(panorama), oldBlur = blur.get(panorama), oldTextures = textures.get(panorama), oldPaths = paths.get(null);
        net.minecraft.util.ResourceLocation[] loaded = new net.minecraft.util.ResourceLocation[6];
        for (int i = 0; i < 6; i++) loaded[i] = new net.minecraft.util.ResourceLocation("clientfeatures:loaded/panorama_" + i);
        version.set(panorama, "26.3"); blur.set(panorama, jp.yellowmqo.clientfeatures.title.TitleSettings.blur); textures.set(panorama, loaded); paths.set(null, loaded);
        try {
            SettingsSession.begin(new FeatureScreen(null));
            jp.yellowmqo.clientfeatures.title.TitleSettings.panorama = "26.2"; jp.yellowmqo.clientfeatures.title.TitleSettings.save();
            SettingsSession.cancelChanges();
            assertEquals("26.3", jp.yellowmqo.clientfeatures.title.TitleSettings.panorama);
            assertSame(loaded, paths.get(null)); assertSame(loaded, textures.get(panorama));
            // 同じ設定で要求しても、保持した画像をそのまま返せることを確認します。
            ((jp.yellowmqo.clientfeatures.title.PanoramaTextures) panorama).request("26.3", jp.yellowmqo.clientfeatures.title.TitleSettings.blur);
            assertSame(loaded, ((jp.yellowmqo.clientfeatures.title.PanoramaTextures) panorama).textures());
        } finally {
            if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
            version.set(panorama, oldVersion); blur.set(panorama, oldBlur); textures.set(panorama, oldTextures); paths.set(null, oldPaths);
        }
    }
}
