package jp.yellowmqo.clientfeatures.xaerowaypoints;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.Test;
import static org.junit.Assert.*;

public class WaypointColorsTest {
    @SuppressWarnings("unused") private static final class Waypoint { private final int color; Waypoint(int color) { this.color = color; } }

    @Test public void freeColoursKeepTheNearestStandardNumber() {
        for (int i = 0; i < 16; i++) assertEquals("標準の色は番号のまま保存します", i, WaypointColors.encode(WaypointColors.COLORS[i]));
        for (int rgb : new int[] {0x123456, 0xFEDCBA, 0x000001, 0xFFFFFE, 0xF08300}) {
            int color = WaypointColors.encode(rgb);
            assertTrue("負の番号はXaeroが「自動」として扱うため使いません", color > 16);
            assertTrue(WaypointColors.custom(color)); assertEquals(rgb, WaypointColors.rgb(color));
            assertEquals("文字で保存して読み直しても同じです", color, Integer.parseInt(Integer.toString(color)));
        }
        assertEquals("この機能がない環境では、近い標準色になります", 6, WaypointColors.encode(0xF08300) % 16);
    }
    @Test public void hooksReplaceOnlyFreeColours() {
        Waypoint free = new Waypoint(WaypointColors.encode(0xF08300)), standard = new Waypoint(12);
        assertEquals(0xFFF08300, WaypointColors.paint(0xFFFFAA00, free)); assertEquals(0xFFFF0000, WaypointColors.paint(0xFFFF0000, standard));
        assertEquals(WaypointColors.encode(0xF08300), WaypointColors.raw(free, 6)); assertEquals(12, WaypointColors.raw(standard, 12));
        assertEquals(3, WaypointColors.received(19, 16)); assertEquals(WaypointColors.encode(0xF08300), WaypointColors.received(WaypointColors.encode(0xF08300), 16));
        // 編集画面の値は、番号に1を足したものです。
        assertEquals(0, WaypointColors.listed(WaypointColors.encode(0xF08300) + 1)); assertEquals("自由な色 #F08300", WaypointColors.label("-"));
        assertEquals(0, WaypointColors.listed(0)); assertEquals("-", WaypointColors.label("-")); assertEquals(5, WaypointColors.listed(5));
    }
    /** 設定画面と同じ色の画面を、設定の編集を始めずに開き、完了で選んだ色だけを渡します。 */
    @Test public void pickerUsesTheSharedScreenWithoutASettingsSession() throws Exception {
        new net.minecraft.client.resources.LanguageManager(null, "ja_JP");
        for (int[] size : new int[][] {{320, 240}, {401, 224}, {427, 240}, {960, 540}}) {
            int[] accepted = {-1};
            WaypointColorScreen screen = new WaypointColorScreen(null, 0xF08300, rgb -> accepted[0] = rgb);
            screen.width = size[0]; screen.height = size[1] - 24; screen.initGui();
            java.lang.reflect.Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true);
            GuiButton red = null;
            for (Object each : (java.util.List<?>) field.get(screen)) {
                GuiButton button = (GuiButton) each;
                assertTrue(button.id + "", button.xPosition >= 0 && button.xPosition + button.width <= size[0] && button.yPosition + button.height <= size[1]);
                if (button.id == 1004) red = button;
            }
            java.lang.reflect.Method action = jp.yellowmqo.clientfeatures.gui.ColorPicker.class.getDeclaredMethod("actionPerformed", GuiButton.class); action.setAccessible(true);
            action.invoke(screen, red); assertEquals("選ぶだけでは渡しません", -1, accepted[0]);
            java.lang.reflect.Method complete = jp.yellowmqo.clientfeatures.gui.SettingsScreen.class.getDeclaredMethod("completeSettings"); complete.setAccessible(true);
            assertEquals(true, complete.invoke(screen)); assertEquals(0xFF5555, accepted[0]);
            java.lang.reflect.Field active = jp.yellowmqo.clientfeatures.gui.SettingsSession.class.getDeclaredField("active"); active.setAccessible(true);
            assertNull("設定の編集を始めません", active.get(null));
        }
    }
}
