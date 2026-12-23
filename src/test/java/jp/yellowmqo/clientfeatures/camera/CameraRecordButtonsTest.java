package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

// 「位置・視点」「プリセット」のタブの上書き・削除は、同じボタンを2回押したときだけ実行し、間にほかの操作をすると取り消します。
public class CameraRecordButtonsTest {
    private static Object field(Object target, String name) throws Exception {
        Field field = CameraScreen.class.getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private static void set(Object target, String name, Object value) throws Exception {
        Field field = CameraScreen.class.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
    }
    private static void press(CameraScreen screen, int id) { screen.actionPerformed(new GuiButton(id, 0, 0, "")); }

    @Test public void deletingARecordNeedsTwoPressesInARow() throws Exception {
        CameraScreen screen = new CameraScreen(new CameraClient());
        CameraProfiles profiles = (CameraProfiles) field(screen, "profiles");
        profiles.positions.entries.add(new CameraPositions.Position("本拠地", "local:test", 0, 1, 2, 3, 0, 0));
        set(screen, "positionIndex", 0);
        press(screen, 43);
        assertEquals(43, field(screen, "armed")); assertEquals(1, profiles.positions.entries.size());
        // 別のボタンを押すと確認を取り消し、次の1回では削除しません。
        press(screen, 99);
        assertEquals(0, field(screen, "armed"));
        press(screen, 43); assertEquals(1, profiles.positions.entries.size());
        press(screen, 43); assertEquals(0, profiles.positions.entries.size());
    }
    @Test public void overwritingAPresetNeedsTwoPresses() throws Exception {
        CameraScreen screen = new CameraScreen(new CameraClient());
        CameraProfiles profiles = (CameraProfiles) field(screen, "profiles");
        int index = profiles.create("夕景", profiles.current);
        set(screen, "selected", index); set(screen, "presetName", "夕景・望遠");
        press(screen, 5);
        assertEquals("夕景", profiles.presets.get(index).name); assertEquals(5, field(screen, "armed"));
        press(screen, 5);
        assertEquals("夕景・望遠", profiles.presets.get(index).name); assertEquals(0, field(screen, "armed"));
    }
}
