package jp.yellowmqo.clientfeatures.rtm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import static org.junit.Assert.*;

public class RtmButtonPagesTest {
    private static final int LEFT = 104, TOP = 54;
    @After public void cleanup() { RtmToolsSettings.enabled = false; RtmToolsSettings.customButtonPages = false; }

    private static List<GuiButton> panel(int count) {
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        buttons.add(new GuiButton(101, 0, 0, 20, 20, "<"));
        // RTMと同じく、3列・横57 px・縦24 pxの間隔で並べます。
        for (int i = 0; i < count; i++) buttons.add(new GuiButton(2000 + i, LEFT + i % 3 * 57, TOP + i / 3 * 24, 54, 20, ""));
        return buttons;
    }
    private static GuiButton find(List<GuiButton> buttons, int id) {
        for (GuiButton button : buttons) if (button.id == id) return button;
        return null;
    }
    private static int controls(List<GuiButton> buttons) {
        int count = 0;
        for (GuiButton button : buttons) if (button instanceof RtmButtonPages.Control) count++;
        return count;
    }

    @Test public void splitsOnlyFromTheSixteenthButton() {
        assertEquals(1, RtmButtonPages.pageCount(0));
        assertEquals(1, RtmButtonPages.pageCount(15));
        assertEquals(2, RtmButtonPages.pageCount(16));
        assertEquals(2, RtmButtonPages.pageCount(30));
        assertEquals(3, RtmButtonPages.pageCount(31));
    }

    @Test public void leavesPanelsAloneWhenDisabledOrSmall() {
        GuiScreen screen = new GuiScreen();
        for (boolean enabled : new boolean[] {false, true}) for (boolean pages : new boolean[] {false, true}) {
            RtmToolsSettings.enabled = enabled; RtmToolsSettings.customButtonPages = pages;
            List<GuiButton> buttons = panel(enabled && pages ? 15 : 20);
            RtmButtonPages.apply(screen, buttons);
            assertEquals(0, controls(buttons));
            for (GuiButton button : buttons) assertTrue(button.visible);
        }
    }

    @Test public void placesThinArrowsBelowTheFifthRowAndTurnsPages() {
        RtmToolsSettings.enabled = true; RtmToolsSettings.customButtonPages = true;
        GuiScreen screen = new GuiScreen();
        List<GuiButton> buttons = panel(17);
        RtmButtonPages.apply(screen, buttons);
        assertEquals(3, controls(buttons));
        GuiButton previous = find(buttons, RtmButtonPages.PREVIOUS_ID), next = find(buttons, RtmButtonPages.NEXT_ID);
        // 5段目の下端(先頭から116 px)の2 px下に、高さ12 pxで置きます。
        assertEquals(TOP + 118, previous.yPosition);
        assertEquals(12, previous.height);
        assertTrue("ホットバーの枠(上端から137 px)に重ならないこと", previous.yPosition + previous.height <= TOP - 4 + 137);
        assertEquals(LEFT, previous.xPosition);
        assertEquals(LEFT + 2 * 57 + 54, next.xPosition + next.width);
        assertFalse(previous.enabled); assertTrue(next.enabled);
        for (int i = 0; i < 17; i++) assertEquals(i < 15, find(buttons, 2000 + i).visible);
        // 2ページ目の先頭は1段目の左端に置きます。
        assertEquals(LEFT, find(buttons, 2015).xPosition);
        assertEquals(TOP, find(buttons, 2015).yPosition);
        assertEquals(LEFT + 57, find(buttons, 2016).xPosition);

        RtmButtonPages.turn(screen, buttons, 1);
        for (int i = 0; i < 17; i++) assertEquals(i >= 15, find(buttons, 2000 + i).visible);
        assertTrue(previous.enabled); assertFalse(next.enabled);
        RtmButtonPages.turn(screen, buttons, 1);
        assertTrue(find(buttons, 2015).visible);

        // 選択リストからの復帰などで作り直しても、同じ画面ではページを保ちます。
        List<GuiButton> rebuilt = panel(17);
        RtmButtonPages.apply(screen, rebuilt);
        assertEquals(3, controls(rebuilt));
        assertFalse(find(rebuilt, 2000).visible); assertTrue(find(rebuilt, 2016).visible);
        // 矢印の残ったままタブを再構築しても重複させません。
        RtmButtonPages.apply(screen, rebuilt);
        assertEquals(3, controls(rebuilt));
        // 別の画面は1ページ目から始めます。
        List<GuiButton> other = panel(17);
        RtmButtonPages.apply(new GuiScreen(), other);
        assertTrue(find(other, 2000).visible);
    }

    @Test public void removesArrowsWhenTheTabHasNoCustomButtons() {
        RtmToolsSettings.enabled = true; RtmToolsSettings.customButtonPages = true;
        GuiScreen screen = new GuiScreen();
        List<GuiButton> buttons = panel(16);
        RtmButtonPages.apply(screen, buttons);
        buttons.removeIf(button -> button.id >= 2000 && button.id <= 2999);
        RtmButtonPages.apply(screen, buttons);
        assertEquals(0, controls(buttons));
    }

    @Test public void trianglesFitInsideTheButtonFrameAndPointTheRightWay() {
        for (int direction : new int[] {-1, 1}) {
            int[][] columns = RtmButtonPages.triangle(10, 20, 20, 12, direction);
            int tip = direction < 0 ? 0 : columns.length - 1, base = columns.length - 1 - tip;
            assertEquals(1, columns[tip][2] - columns[tip][1]);
            assertEquals(7, columns[base][2] - columns[base][1]);
            for (int[] column : columns) {
                // 枠(上下2 px・左右2 px)の内側に収めます。
                assertTrue(column[0] >= 12 && column[0] < 28);
                assertTrue(column[1] >= 22 && column[2] <= 30);
            }
        }
        assertEquals("2 / 3", RtmButtonPages.label(1, 3));
    }
}
