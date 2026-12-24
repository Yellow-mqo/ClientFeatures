package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;

import cpw.mods.fml.client.config.GuiSlider;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraRevisionTest {
    @Test public void commonCameraInfoControlsUseVanillaWidgetsWithSpaceBetweenRows() throws Exception {
        CameraPresetScreen screen = new CameraPresetScreen(null);
        screen.width = 320; screen.height = 216;
        screen.initGui();
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true);
        @SuppressWarnings("unchecked") List<GuiButton> buttons = (List<GuiButton>) field.get(screen);
        GuiButton[] toggles = new GuiButton[CameraInfo.LABELS.length];
        GuiSlider scale = null;
        for (GuiButton button : buttons) {
            if (button.id >= 50 && button.id < 50 + toggles.length) toggles[button.id - 50] = button;
            if (button.id == 60) scale = (GuiSlider) button;
        }
        assertNotNull(scale);
        for (int i = 0; i < toggles.length; i++) {
            GuiButton toggle = toggles[i];
            assertTrue(((CameraToggle) toggle).vanillaStyle);
            if (i >= 2) assertTrue(toggle.yPosition > toggles[i - 2].yPosition + toggles[i - 2].height);
            assertTrue(scale.yPosition > toggle.yPosition + toggle.height);
        }
        assertTrue(scale.yPosition + scale.height <= screen.height - 63);
    }
    @Test public void worldSelectionFiltersRecordsAndDeletesTheChosenRecordOnly() throws Exception {
        CameraPresetScreen screen = new CameraPresetScreen(null);
        screen.width = 320;
        screen.height = 216;
        Field font = GuiScreen.class.getDeclaredField("fontRendererObj");
        font.setAccessible(true);
        font.set(screen, new FontRenderer(new GameSettings(), new ResourceLocation("font/ascii.png"), null, false) {
            @Override protected void bindTexture(ResourceLocation texture) {}
            @Override protected InputStream getResourceInputStream(ResourceLocation resource) { return new ByteArrayInputStream(new byte[0]); }
        });

        Field draftField = CameraPresetScreen.class.getDeclaredField("draft");
        draftField.setAccessible(true);
        CameraPositions positions = ((CameraProfiles) draftField.get(screen)).positions;
        positions.entries.clear();
        positions.add(new CameraPositions.Position("本拠地", "local:railway", 0, 1, 2, 3, 4, 5));
        positions.add(new CameraPositions.Position("サーバー駅", "server:railway", 0, 1, 2, 3, 4, 5));
        positions.add(new CameraPositions.Position("別ディメンション", "local:railway", 1, 1, 2, 3, 4, 5));

        Field controls = GuiScreen.class.getDeclaredField("buttonList");
        controls.setAccessible(true);
        @SuppressWarnings("unchecked") List<GuiButton> buttons = (List<GuiButton>) controls.get(screen);
        Field name = CameraPresetScreen.class.getDeclaredField("name");
        name.setAccessible(true);

        screen.selectSection(1);
        String[] expectedTabs = {"情報表示", "位置記録", "プリセット", "保存先", "その他"};
        for (int i = 0; i < expectedTabs.length; i++) assertEquals(expectedTabs[i], button(buttons, 100 + i).displayString);
        CameraDropdown worlds = (CameraDropdown) button(buttons, 28);
        CameraDropdown records = (CameraDropdown) button(buttons, 27);
        assertEquals(button(buttons, 100).xPosition, worlds.xPosition);
        assertEquals(worlds.xPosition, records.xPosition);
        assertEquals("本拠地", ((GuiTextField) name.get(screen)).getText());
        assertTrue(records.wheel(records.xPosition, records.yPosition, -1));
        assertEquals("別ディメンション", ((GuiTextField) name.get(screen)).getText());
        assertTrue(worlds.wheel(worlds.xPosition, worlds.yPosition, -1));
        assertEquals("サーバー駅", ((GuiTextField) name.get(screen)).getText());

        screen.selectSection(4);
        assertEquals(button(buttons, 100).xPosition, button(buttons, 16).xPosition);
        assertFalse(buttons.stream().anyMatch(button -> button.id == 15));
        // どの高さでも同じ並びで1段ずつ全幅に置き、題を付けたまとまりに分けます。収まらない画面ではスクロールします。
        int originalHeight = screen.height;
        for (int height : new int[] {216, 240, 275, 300, 334, 400, 435, 436}) {
            screen.height = height;
            screen.scrollBy(-1000);
            screen.initGui();
            GuiButton startup = button(buttons, 16), unit = button(buttons, 17), reset = button(buttons, 25), gallery = button(buttons, 31), click = button(buttons, 34),
                wide = button(buttons, 18), spout = button(buttons, 35), lastTab = button(buttons, 104);
            int left = button(buttons, 100).xPosition, right = lastTab.xPosition + lastTab.width;
            for (GuiButton row : new GuiButton[] {startup, gallery, reset, wide, spout}) {
                assertEquals(left, row.xPosition);
                assertEquals(right, row.xPosition + row.width);
            }
            assertEquals(right, unit.xPosition + unit.width);
            assertTrue(unit.yPosition >= startup.yPosition + startup.height);
            assertTrue(reset.yPosition >= unit.yPosition + unit.height + 8);
            assertTrue(click.yPosition >= gallery.yPosition + gallery.height);
            assertEquals(right, click.xPosition + click.width);
            // 題は、まとまりの先頭の段のすぐ上に置き、前のまとまりの段から離します。
            GuiButton[] first = {startup, gallery, spout, wide}, above = {null, reset, click, spout};
            assertEquals(first.length, CameraPresetScreen.OTHER_HEADINGS.length);
            for (int i = 0; i < first.length; i++) {
                int heading = CameraPresetScreen.OTHER_HEADING_ROWS[i];
                assertEquals(12, first[i].yPosition - heading);
                if (i == 0) assertEquals(37, heading); else assertTrue(heading >= above[i].yPosition + above[i].height + 8);
            }
            assertEquals(height < 436, screen.maxScroll() > 0);
            assertRowsScroll(screen, buttons, 15, 16, 17, 18, 25, 31, 34, 35);
        }
        // 未保存の警告などからの移動では、収まらない項目も見える位置までスクロールします。
        screen.height = 216;
        ((CameraProfiles) draftField.get(screen)).startup.wideLens = !((CameraProfiles) draftField.get(screen)).startup.wideLens;
        screen.revealSetting(24);
        assertTrue(button(buttons, 18).visible);
        ((CameraProfiles) draftField.get(screen)).startup.wideLens = !((CameraProfiles) draftField.get(screen)).startup.wideLens;
        screen.revealSetting(24);
        assertTrue(button(buttons, 16).visible);
        ((CameraProfiles) draftField.get(screen)).startup.spout = true;
        screen.revealSetting(24);
        assertTrue(button(buttons, 35).visible);
        ((CameraProfiles) draftField.get(screen)).startup.spout = false;
        screen.revealSetting(25);
        assertTrue(button(buttons, 25).visible);
        screen.keyTyped((char) 0, org.lwjgl.input.Keyboard.KEY_NEXT);
        assertEquals(screen.maxScroll(), screen.scrollOffset());
        screen.selectSection(0); screen.selectSection(4);
        assertEquals(0, screen.scrollOffset());
        // 起動時にリセットしない間は画角の欄を使えません。範囲外の値が残っているときは直せます。
        CameraStartup startup = ((CameraProfiles) draftField.get(screen)).startup;
        startup.resetFov = false; startup.value = "70.0"; screen.initGui();
        assertFalse(button(buttons, 17).enabled);
        startup.value = "999"; screen.initGui();
        assertTrue(button(buttons, 17).enabled);
        startup.resetFov = true; startup.value = "70.0"; screen.initGui();
        assertTrue(button(buttons, 17).enabled);
        startup.resetFov = false;

        // 「記録に含める設定...」は位置記録のタブにあり、Escでもタブへ戻ります。
        screen.selectSection(1);
        for (int height : new int[] {216, 233, 240, 296}) {
            screen.height = height;
            screen.scrollBy(-1000);
            screen.initGui();
            GuiButton load = button(buttons, 29), save = button(buttons, 30), scope = button(buttons, 15), lastTab = button(buttons, 104);
            assertEquals(lastTab.xPosition + lastTab.width, scope.xPosition + scope.width);
            assertEquals(load.yPosition, save.yPosition);
            assertTrue(load.xPosition + load.width < save.xPosition);
            assertTrue(scope.yPosition >= load.yPosition + load.height);
            assertEquals(load.xPosition, scope.xPosition);
            assertEquals(height < 233, screen.maxScroll() > 0);
            assertRowsScroll(screen, buttons, 14, 15, 27, 28, 29, 30);
        }
        // スクロールしても入力中の名前の欄は作り直しません。
        screen.height = 216; screen.initGui();
        GuiTextField typing = (GuiTextField) name.get(screen);
        typing.setFocused(true);
        screen.scrollBy(CameraPresetScreen.SCROLL_STEP);
        assertSame(typing, name.get(screen));
        assertTrue(typing.isFocused());
        screen.height = originalHeight;
        screen.initGui();
        screen.actionPerformed(button(buttons, 15));
        assertEquals("位置記録へ戻る", button(buttons, 15).displayString);
        assertNotNull(button(buttons, 70));
        assertTrue(button(buttons, 9000).visible);
        screen.keyTyped((char) 0, org.lwjgl.input.Keyboard.KEY_ESCAPE);
        assertEquals("記録に含める設定...", button(buttons, 15).displayString);
        assertFalse(button(buttons, 9000).visible);

        screen.selectSection(1);
        assertEquals("サーバー駅", ((GuiTextField) name.get(screen)).getText());
        screen.actionPerformed(button(buttons, 14));
        screen.actionPerformed(button(buttons, 14));
        assertEquals(2, positions.entries.size());
        for (CameraPositions.Position position : positions.entries) assertEquals("local:railway", position.world);
        assertNotEquals("サーバー駅", ((GuiTextField) name.get(screen)).getText());
    }

    /** 先頭から最後までスクロールすると、どの項目も一度は全体が見え、見えている項目は「未保存」の表示より上に収まります。 */
    private static void assertRowsScroll(CameraPresetScreen screen, List<GuiButton> buttons, int... ids) {
        java.util.Set<Integer> expected = new java.util.TreeSet<Integer>(), seen = new java.util.TreeSet<Integer>();
        for (int step = 0; ; step++) {
            for (int id : ids) for (GuiButton button : buttons) if (button.id == id) {
                expected.add(id);
                boolean inside = button.yPosition >= 37 && button.yPosition + button.height <= screen.height - 63;
                assertEquals("id=" + id + " y=" + button.yPosition, inside, button.visible);
                if (inside) seen.add(id);
            }
            if (screen.scrollOffset() >= screen.maxScroll()) break;
            assertTrue(step < 20);
            screen.scrollBy(CameraPresetScreen.SCROLL_STEP);
        }
        assertEquals(expected, seen);
        screen.scrollBy(-1000);
        assertEquals(0, screen.scrollOffset());
    }

    private static GuiButton button(List<GuiButton> buttons, int id) {
        return buttons.stream().filter(button -> button.id == id).findFirst().orElseThrow(() -> new AssertionError(id));
    }

    @Test public void positionRecordsRoundTripOnlyTheSettingsSelectedAtCapture() {
        CameraProfiles profiles = new CameraProfiles();
        profiles.current.fov = 38.5;
        profiles.current.exposure = 120;
        profiles.current.depthOfField = true;
        profiles.current.focusDistance = 4.5;
        profiles.navigation.followMode = FollowMode.LIVE_VIEW;
        profiles.positionSettings = CameraPositionSettings.LENS.flag() | CameraPositionSettings.FOCUS.flag()
            | CameraPositionSettings.NAVIGATION.flag();
        CameraPositions.Position saved = new CameraPositions.Position("撮影地点", "local:test", 0, 1, 2, 3, 4, 5);
        saved.settings.putAll(CameraPositionSettings.capture(profiles));
        profiles.positions.add(saved);
        profiles.positions.add(new CameraPositions.Position("旧形式", "local:test", 0, 1, 2, 3, 4, 5));
        profiles.positionSettings = CameraPositionSettings.EXPOSURE.flag();
        profiles.current.fov = 80;
        profiles.current.exposure = -40;
        profiles.current.focusDistance = 30;
        profiles.navigation.followMode = FollowMode.OFF;

        CameraProfiles loaded = CameraProfiles.read(profiles.properties());
        assertEquals(CameraPositionSettings.EXPOSURE.flag(), loaded.positionSettings);
        CameraPositionSettings.restore(loaded, loaded.positions.entries.get(1).settings);
        assertEquals(80, loaded.current.fov, 0);
        CameraPositionSettings.restore(loaded, loaded.positions.entries.get(0).settings);
        assertEquals(38.5, loaded.current.fov, 0);
        assertEquals(4.5, loaded.current.focusDistance, 0);
        assertEquals(-40, loaded.current.exposure);
        assertTrue(loaded.current.depthOfField);
        assertEquals(FollowMode.LIVE_VIEW, loaded.navigation.followMode);

        Properties all = new Properties();
        loaded.current.write(all, "camera.current.");
        loaded.navigation.write(all);
        loaded.positionSettings = (1 << CameraPositionSettings.values().length) - 1;
        assertEquals(all, CameraPositionSettings.capture(loaded));
    }

    @Test public void cameraStartupFovPersistsBothUnitsAndRespectsTheSwitch() {
        CameraProfiles profiles = new CameraProfiles();
        profiles.current.fov = 35;
        profiles.startup.value = "89.5";
        profiles.startup.apply(profiles.current);
        assertEquals(35, profiles.current.fov, 0);
        profiles.startup.resetFov = true;
        profiles.startup.changeUnit();
        CameraProfiles loaded = CameraProfiles.read(profiles.properties());
        assertTrue(loaded.startup.millimeters);
        loaded.startup.apply(loaded.current);
        assertEquals(89.5, loaded.current.fov, 1e-9);
        loaded.startup.value = "0.1";
        loaded.startup.apply(loaded.current);
        // 超広角(実験的機能)が無効なら、起動時の画角も110度に収めます。
        assertEquals(110, loaded.current.fov, 0);
        loaded.startup.spout = true;
        assertTrue(CameraProfiles.read(loaded.properties()).startup.spout);
        loaded.startup.wideLens = true;
        assertTrue(CameraProfiles.read(loaded.properties()).startup.wideLens);
        loaded.startup.apply(loaded.current);
        assertEquals(180, loaded.current.fov, 0);
        loaded.startup.value = "NaN";
        assertFalse(loaded.startup.validValue());
        try { loaded.validate(); fail(); } catch (IllegalArgumentException expected) { }
    }

    @Test public void roundedPhotoFillsTheCanvasEdgeInBothPngOrientations() throws Exception {
        for (int mode : new int[] {1, 2}) for (boolean flip : new boolean[] {false, true}) {
            CameraSettings s = new CameraSettings(); s.aspect = 7; s.flipped = flip; s.barMode = mode; s.scale = 125;
            CameraGeometry g = new CameraGeometry(53, 31, s, 8192);
            try (CameraRaster raster = new CameraRaster(g.renderWidth, g.renderHeight)) {
                int[] pixels = new int[g.renderWidth * g.renderHeight]; java.util.Arrays.fill(pixels, 0x406080);
                raster.tile(0, 0, g.renderWidth, g.renderHeight, pixels, g.renderWidth);
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); CameraPng.write(bytes, raster, g, s);
                java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
                int x = g.contentX + g.contentWidth / 2, y = g.contentY + g.contentHeight / 2;
                if (g.contentWidth == g.outputWidth) {
                    assertEquals(0x406080, image.getRGB(0, y) & 0xFFFFFF); assertEquals(0x406080, image.getRGB(image.getWidth() - 1, y) & 0xFFFFFF);
                } else {
                    assertEquals(0x406080, image.getRGB(x, 0) & 0xFFFFFF); assertEquals(0x406080, image.getRGB(x, image.getHeight() - 1) & 0xFFFFFF);
                }
                assertEquals(0, image.getRGB(0, 0) & 0xFFFFFF);
            }
        }
    }
    @Test public void bothCanvasOrientationsHaveNoAccidentalBarsOnAllFourSides() {
        for (int mode : new int[] {1, 2}) for (int aspect : CameraSettings.ASPECT_ORDER) for (boolean flip : new boolean[] {false, true})
            for (int scale : new int[] {25, 100, 125, 400}) {
                CameraSettings s = new CameraSettings(); s.barMode = mode; s.aspect = aspect; s.flipped = flip; s.scale = scale;
                CameraGeometry g = new CameraGeometry(853, 481, s, 8192);
                assertEquals((long) g.outputWidth * (mode == 1 ? 9 : 16), (long) g.outputHeight * (mode == 1 ? 16 : 9));
                assertTrue(g.contentWidth == g.outputWidth || g.contentHeight == g.outputHeight);
                assertTrue(g.contentWidth <= g.outputWidth && g.contentHeight <= g.outputHeight);
                assertEquals(g.contentHeight * s.ratio(853, 481), g.contentWidth, Math.max(1, s.ratio(853, 481)));
            }
    }
    @Test public void landscapeAspectMenuIsOrderedAndLegacySelectionsKeepTheirMeaning() {
        double previous = 0;
        for (int aspect : CameraSettings.ASPECT_ORDER) if (aspect != 0) {
            CameraSettings s = new CameraSettings(); s.aspect = aspect; s.flipped = CameraSettings.portraitAspect(aspect);
            double ratio = s.ratio(1920, 1080); assertTrue(ratio >= 1 && ratio >= previous); previous = ratio;
            assertFalse(s.portrait()); assertEquals(CameraSettings.landscapeLabel(aspect), s.aspectLabel());
        }
        Properties old = new Properties(); old.setProperty("aspect", "5"); old.setProperty("flipped", "false"); old.setProperty("blackBars", "true");
        CameraSettings s = CameraSettings.read(old, ""); assertEquals("1:2", s.aspectLabel()); assertTrue(s.portrait()); assertEquals(1, s.barMode);
        s.barMode = 2; s.playerVisibility = PlayerVisibility.SELF_ONLY; CameraSettings copied = s.copy(); assertEquals(2, copied.barMode); assertEquals(PlayerVisibility.SELF_ONLY, copied.playerVisibility);
    }
    @Test public void playerVisibilityFiltersEachPlayerAndRoundTripsThroughPresets() {
        CameraProfiles profiles = new CameraProfiles();
        assertEquals(PlayerVisibility.OTHERS_ONLY, profiles.current.playerVisibility);
        assertEquals(PlayerVisibility.OTHERS_ONLY, profiles.presets.get(0).settings.playerVisibility);
        PlayerVisibility[] modes = PlayerVisibility.values();
        boolean[] showSelf = {false, true, false, true};
        boolean[] showOthers = {false, false, true, true};
        for (int i = 0; i < modes.length; i++) {
            PlayerVisibility mode = modes[i];
            assertEquals(showSelf[i], mode.shows(true));
            assertEquals(showOthers[i], mode.shows(false));
            profiles.current.playerVisibility = mode;
            int preset = profiles.create("表示設定", profiles.current);
            CameraProfiles restored = CameraProfiles.read(profiles.properties());
            assertEquals(mode, restored.current.playerVisibility);
            restored.apply(0);
            assertEquals(PlayerVisibility.OTHERS_ONLY, restored.current.playerVisibility);
            restored.apply(preset);
            assertEquals(mode, restored.current.playerVisibility);
        }
    }
    @Test public void legacyPlayerVisibilityMigratesForCurrentSettingsAndPresets() {
        Properties old = new Properties();
        old.setProperty("camera.current.showPlayer", "false");
        old.setProperty("camera.presets.count", "1");
        old.setProperty("camera.preset.0.showPlayer", "true");
        CameraProfiles profiles = CameraProfiles.read(old);
        assertEquals(PlayerVisibility.OTHERS_ONLY, profiles.current.playerVisibility);
        assertEquals(PlayerVisibility.ALL, profiles.presets.get(0).settings.playerVisibility);
        old.setProperty("camera.current.playerVisibility", "HIDDEN");
        assertEquals(PlayerVisibility.HIDDEN, CameraProfiles.read(old).current.playerVisibility);
    }
    @Test public void highResolutionConfirmationIsConsumedAndInvalidatedByDimensionChanges() {
        CameraSettings settings = new CameraSettings(); settings.scale = 400;
        CameraGeometry large = new CameraGeometry(3840, 2160, settings, 8192), changed = new CameraGeometry(2560, 1440, settings, 8192);
        CameraApproval gate = new CameraApproval(); assertFalse(gate.request(large, 8192)); assertTrue(gate.waiting(large));
        assertTrue(gate.request(large, 8192)); assertFalse(gate.waiting(large)); assertFalse(gate.request(large, 8192));
        gate.synchronize(changed); assertFalse(gate.waiting(large)); assertFalse(gate.request(changed, 8192)); assertTrue(gate.request(changed, 8192));
        settings.scale = 100; assertTrue(gate.request(new CameraGeometry(854, 480, settings, 8192), 8192));
    }
    @Test public void infoSettingsRemainIndependentOfPhotoAndPositionPresets() {
        CameraProfiles p = new CameraProfiles(); p.info.scale = 150; p.info.visible[0] = false;
        p.current.playerVisibility = PlayerVisibility.HIDDEN; p.current.barMode = 2; int preset = p.create("夕景の撮影", p.current);
        p.apply(0); p.apply(preset); assertEquals(150, p.info.scale); assertFalse(p.info.visible[0]);
        CameraProfiles restored = CameraProfiles.read(p.properties()); assertEquals(PlayerVisibility.HIDDEN, restored.current.playerVisibility); assertEquals(2, restored.current.barMode);
        assertEquals(150, restored.info.scale); assertFalse(restored.info.visible[0]); assertEquals("夕景の撮影", restored.presets.get(preset).name);
    }
}
