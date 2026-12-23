package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraDropdownTest {
    @Test public void scrollingAnOpenPopupDoesNotChangeControlsUnderneathIt() throws Exception {
        CameraControls controls = new CameraControls(); final int[] underlying = {0}, chosen = {0};
        CameraDropdown below = new CameraDropdown(1, 0, 50, 100, () -> Arrays.asList("A", "B", "C"), () -> underlying[0], value -> underlying[0] = value);
        CameraDropdown open = new CameraDropdown(2, 0, 100, 100, () -> Arrays.asList("A", "B", "C", "D", "E", "F"), () -> chosen[0], value -> chosen[0] = value);
        open.toggle(); set(open, "popupY", 40); set(open, "rows", 3);
        Field field = CameraControls.class.getDeclaredField("dropdowns"); field.setAccessible(true);
        @SuppressWarnings("unchecked") List<CameraDropdown> dropdowns = (List<CameraDropdown>) field.get(controls); dropdowns.add(below); dropdowns.add(open);
        assertTrue(controls.wheel(10, 60, -1)); assertEquals(0, underlying[0]); assertEquals(0, chosen[0]); assertTrue(open.expanded());
        Field first = CameraDropdown.class.getDeclaredField("first"); first.setAccessible(true); assertEquals(1, first.getInt(open));
        assertTrue(controls.clickPopup(10, 60)); assertEquals(2, chosen[0]); assertFalse(open.expanded());
    }
    /** 停止タイマーの単位など、操作できないプルダウンはホイールでも変えません。 */
    @Test public void wheelDoesNotChangeADisabledDropdown() {
        final int[] choice = {1};
        CameraDropdown dropdown = new CameraDropdown(1, 0, 100, 100, () -> Arrays.asList("A", "B", "C"), () -> choice[0], value -> choice[0] = value);
        dropdown.enabled = false;
        assertFalse(dropdown.wheel(10, 105, 1)); assertEquals(1, choice[0]);
        dropdown.enabled = true;
        assertTrue(dropdown.wheel(10, 105, 1)); assertEquals(0, choice[0]);
    }
    @Test public void selectingPlayerVisibilityPersistsWhenSwitchingTabs() throws Exception {
        CameraControls controls = new CameraControls();
        CameraSettings settings = new CameraSettings();
        CameraNavigation navigation = new CameraNavigation();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        controls.build(buttons, settings, navigation, 0, 80, 200, () -> {});
        CameraDropdown dropdown = (CameraDropdown) buttons.stream().filter(button -> button.id == 119).findFirst().get();
        assertTrue(controls.action(dropdown));
        set(dropdown, "popupY", 172);
        set(dropdown, "rows", 4);
        assertTrue(controls.clickPopup(10, 190));
        assertEquals(PlayerVisibility.SELF_ONLY, settings.playerVisibility);
        controls.action(buttons.stream().filter(button -> button.id == 301).findFirst().get());
        buttons.clear();
        controls.build(buttons, settings, navigation, 0, 80, 200, () -> {});
        controls.action(buttons.stream().filter(button -> button.id == 300).findFirst().get());
        buttons.clear();
        controls.build(buttons, settings, navigation, 0, 80, 200, () -> {});
        assertEquals(PlayerVisibility.SELF_ONLY, settings.playerVisibility);
        GuiButton restored = buttons.stream().filter(button -> button.id == 119).findFirst().get();
        assertTrue(controls.wheel(restored.xPosition + 2, restored.yPosition + 2, 1));
        assertEquals(PlayerVisibility.HIDDEN, settings.playerVisibility);
    }

    private static void set(Object target, String key, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(key); field.setAccessible(true); field.setInt(target, value);
    }
    @Test public void followDropdownSelectsBothEyeModesAndPreservesLegacySettings() throws Exception {
        java.util.Properties legacy = new java.util.Properties();
        legacy.setProperty("camera.navigation.followPlayer", "true");
        CameraNavigation navigation = CameraNavigation.read(legacy);
        assertEquals(FollowMode.POSITION, navigation.followMode);
        CameraControls controls = new CameraControls();
        controls.action(new GuiButton(303, 0, 0, ""));
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        // 10行と4つのまとまりの表題が収まる高さで組み立てます。
        controls.build(buttons, new CameraSettings(), navigation, 0, 80, 200, 80 + 260, () -> {});
        GuiButton dropdown = buttons.stream().filter(button -> button.id == 129).findFirst().get();
        assertTrue(controls.action(dropdown));
        set(dropdown, "popupY", 110);
        set(dropdown, "rows", 4);
        assertTrue(controls.clickPopup(10, 149));
        assertEquals(FollowMode.VEHICLE_VIEW, navigation.followMode);
        assertTrue(controls.wheel(dropdown.xPosition + 2, dropdown.yPosition + 2, -1));
        assertEquals(FollowMode.LIVE_VIEW, navigation.followMode);
        assertEquals(FollowMode.POSITION, CameraNavigation.read(legacy).followMode);
        // 削除した「起動時の視点」は「位置のみ」として読み込みます。
        java.util.Properties removed = new java.util.Properties();
        removed.setProperty("camera.navigation.followPlayer", "initialView");
        assertEquals(FollowMode.POSITION, CameraNavigation.read(removed).followMode);
        java.util.Properties written = new java.util.Properties();
        navigation.followMode = FollowMode.VEHICLE_VIEW; navigation.write(written);
        assertEquals("vehicleView", written.getProperty("camera.navigation.followPlayer"));
        assertEquals(FollowMode.VEHICLE_VIEW, CameraNavigation.read(written).followMode);
        assertEquals("false", written.getProperty("camera.navigation.followView"));
        navigation.followView = true; navigation.write(written);
        assertTrue(CameraNavigation.read(written).followView);
        assertFalse(CameraNavigation.read(new java.util.Properties()).followView);
    }
    @Test public void viewFollowToggleSitsBelowTheFollowDropdownAndScrollsIntoShortPanels() throws Exception {
        CameraControls controls = new CameraControls();
        controls.action(new GuiButton(303, 0, 0, ""));
        CameraNavigation navigation = new CameraNavigation();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        // 十分な高さでは、プレイヤー追従のすぐ下に置きます。
        controls.build(buttons, new CameraSettings(), navigation, 0, 88, 208, 88 + 260, () -> {});
        GuiButton follow = buttons.stream().filter(button -> button.id == 129).findFirst().get();
        GuiButton view = buttons.stream().filter(button -> button.id == 136).findFirst().get();
        assertEquals(follow.xPosition, view.xPosition); assertEquals(follow.width, view.width);
        assertTrue(view.yPosition >= follow.yPosition + follow.height);
        assertTrue(view.yPosition - follow.yPosition <= 24);
        // 回り込まない追従モードでは操作できません。
        assertFalse(view.enabled);
        navigation.followMode = FollowMode.VEHICLE_VIEW;
        buttons.clear(); controls.build(buttons, new CameraSettings(), navigation, 0, 88, 208, 88 + 260, () -> {});
        view = buttons.stream().filter(button -> button.id == 136).findFirst().get();
        assertTrue(view.enabled);
        assertTrue(controls.wheel(view.xPosition + 2, view.yPosition + 2, 1)); assertTrue(navigation.followView);
        // 最小のGUIの高さ(240)では、▲▼で最後の行まで表示でき、どのボタンも下端を越えません。
        int bottom = 240 - 46; boolean reached = false;
        for (int scroll = 0; scroll < 10; scroll++) {
            buttons.clear(); controls.build(buttons, new CameraSettings(), navigation, 0, 88, 208, bottom, () -> {});
            for (GuiButton button : buttons) assertTrue(button.yPosition + button.height <= bottom);
            reached |= buttons.stream().anyMatch(button -> button.id == 136);
            GuiButton down = buttons.stream().filter(button -> button.id == 133).findFirst().orElse(null);
            if (down == null || !down.enabled) break;
            assertTrue(controls.scrollEffects(down.id));
        }
        assertTrue(reached);
    }
    @Test public void wheelOverTheButtonOfAnOpenDropdownScrollsInsteadOfSelecting() throws Exception {
        final int[] choice = {0};
        CameraDropdown dropdown = new CameraDropdown(1, 0, 100, 100, () -> Arrays.asList("A", "B", "C", "D"), () -> choice[0], value -> choice[0] = value);
        dropdown.toggle(); set(dropdown, "popupY", 40); set(dropdown, "rows", 2);
        assertTrue(dropdown.wheel(10, 105, -1)); assertEquals(0, choice[0]);
        Field first = CameraDropdown.class.getDeclaredField("first"); first.setAccessible(true); assertEquals(1, first.getInt(dropdown));
    }
}
