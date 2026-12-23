package jp.yellowmqo.clientfeatures.xaerowaypoints;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.junit.Test;
import static org.junit.Assert.*;

public class WaypointTextSyncTest {
    /** XaeroのGuiAddWaypointと同じく、keyTypedの中でだけ入力欄を読み取る画面です。 */
    private static final class WaypointScreen extends GuiScreen {
        GuiTextField name = new GuiTextField(null, 0, 0, 200, 20);
        GuiTextField initial = new GuiTextField(null, 0, 0, 50, 20);
        String savedName = "", savedInitial = "";
        int calls;
        WaypointScreen() { name.setFocused(true); }
        @Override protected void keyTyped(char character, int key) {
            assertEquals('\0', character);
            assertEquals(0, key);
            calls++;
            GuiTextField focused = name.isFocused() ? name : initial;
            focused.textboxKeyTyped(character, key);
            if (focused == name && !name.getText().isEmpty()) initial.setText(name.getText().substring(0, 1).toUpperCase());
            savedName = name.getText();
            savedInitial = initial.getText();
        }
    }

    @Test public void textWrittenDirectlyByAnImeReachesTheScreenOnce() {
        WaypointScreen screen = new WaypointScreen();
        WaypointTextSync sync = new WaypointTextSync();
        assertFalse(sync.update(screen));
        screen.name.writeText("東京駅");
        assertEquals("", screen.savedName);
        assertTrue(sync.update(screen));
        assertEquals("東京駅", screen.savedName);
        assertEquals("東", screen.savedInitial);
        // 反映で変わった頭文字を、新しい入力として扱いません。
        assertFalse(sync.update(screen));
        assertEquals(1, screen.calls);
    }

    @Test public void textIsInsertedAtTheCursorAndTheCursorStaysThere() {
        WaypointScreen screen = new WaypointScreen();
        screen.name.setText("東京駅");
        screen.name.setCursorPosition(2);
        WaypointTextSync sync = new WaypointTextSync();
        sync.update(screen);
        screen.name.writeText("中央");
        assertTrue(sync.update(screen));
        assertEquals("東京中央駅", screen.savedName);
        assertEquals(4, screen.name.getCursorPosition());
    }

    @Test public void rebuiltOrUnfocusedFieldsAreOnlyRecorded() {
        WaypointScreen screen = new WaypointScreen();
        WaypointTextSync sync = new WaypointTextSync();
        sync.update(screen);
        // ウィンドウの大きさの変更などで、入力欄が作り直された場合です。
        screen.name = new GuiTextField(null, 0, 0, 200, 20);
        screen.name.setText("新宿");
        screen.name.setFocused(true);
        assertFalse(sync.update(screen));
        screen.initial.setText("S");
        assertFalse(sync.update(screen));
        assertEquals(0, screen.calls);
        // 別の画面に替わったときも、最初の文字は記録だけします。
        WaypointScreen next = new WaypointScreen();
        next.name.setText("渋谷");
        assertFalse(sync.update(next));
    }
}
