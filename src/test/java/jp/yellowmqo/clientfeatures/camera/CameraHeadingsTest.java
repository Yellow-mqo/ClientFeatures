package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

// カメラパネルの見た目の配置を確かめます。まとまりの表題が行と重ならず先頭の行の上にも入ること、今の側の矢印を押せないこと。
public class CameraHeadingsTest {
    private static final int TOP = 88;

    /** 表題の文字(高さ8 px)が、直前の行の下端より下、直後の行の上端より上に収まります。 */
    @Test public void headingsSitInTheGapsAboveEachGroup() {
        for (int bottom : new int[] {240, 300, 400}) for (int tab = 0; tab < 4; tab++) {
            CameraControls controls = new CameraControls();
            controls.action(new GuiButton(300 + tab, 0, 0, ""));
            List<GuiButton> buttons = new ArrayList<GuiButton>();
            controls.build(buttons, new CameraSettings(), new CameraNavigation(), 8, TOP, 208, bottom, () -> {});
            List<Integer> tops = controls.headingTops();
            assertFalse("tab " + tab, tops.isEmpty());
            // 最初の表題は、見出し(カメラ設定 > タブ名)の下の、行のない部分に入ります。
            assertTrue("tab " + tab, tops.get(0) >= TOP);
            // 表題は、上下の行の間の中央に置きます(上下の余白の差は1 px以内)。
            for (int heading : tops) {
                int above = TOP, below = Integer.MAX_VALUE;
                for (GuiButton button : buttons) {
                    if (button.id >= 300 && button.id < 310 || button.id == 132 || button.id == 133) continue;
                    if (button.yPosition + button.height <= heading) above = Math.max(above, button.yPosition + button.height);
                    if (button.yPosition >= heading + 8) below = Math.min(below, button.yPosition);
                }
                if (above == TOP) continue;
                assertTrue("tab " + tab + " heading " + heading, Math.abs((heading - above) - (below - heading - 8)) <= 1);
            }
            for (int heading : tops) {
                for (GuiButton button : buttons) {
                    if (button.id >= 300 && button.id < 310 || button.id == 132 || button.id == 133) continue;
                    boolean overlaps = heading < button.yPosition + button.height && heading + 8 > button.yPosition;
                    assertFalse("tab " + tab + " bottom " + bottom + " heading " + heading + " button " + button.id + " y " + button.yPosition, overlaps);
                }
            }
        }
    }
    /** スクロールして途中の行から見えるときも、そのまとまりの表題を先頭に出します。 */
    @Test public void scrolledTabsKeepTheHeadingOfTheFirstVisibleRow() {
        CameraControls controls = new CameraControls();
        controls.action(new GuiButton(302, 0, 0, ""));
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        controls.build(buttons, new CameraSettings(), new CameraNavigation(), 8, TOP, 208, 200, () -> {});
        assertEquals("被写界深度", controls.headingLabels().get(0));
        controls.scrollEffects(133);
        buttons.clear();
        controls.build(buttons, new CameraSettings(), new CameraNavigation(), 8, TOP, 208, 200, () -> {});
        assertEquals("被写界深度", controls.headingLabels().get(0));
        // 先頭の表題は、表題の行(TOPからHEADING)の上下中央に置きます。
        assertEquals(TOP + CameraControls.HEADING / 2 - 4, (int) controls.headingTops().get(0));
    }
    /** パネルの左右の切り替えは、今の側の矢印を押せず、反対側の矢印だけを押せます。 */
    @Test public void arrowOfTheCurrentSideCannotBePressed() {
        boolean[] onLeft = {true};
        CameraButton left = new CameraButton(9, 0, 0, 32, 18, "").arrow(-1).selected(() -> onLeft[0]);
        CameraButton right = new CameraButton(10, 40, 0, 32, 18, "").arrow(1).selected(() -> !onLeft[0]);
        assertFalse(left.mousePressed(null, 5, 5)); assertTrue(right.mousePressed(null, 45, 5));
        onLeft[0] = false;
        assertTrue(left.mousePressed(null, 5, 5)); assertFalse(right.mousePressed(null, 45, 5));
    }
    /** 表題の行を足しても、各タブのまとまりの順序は変わりません。 */
    @Test public void groupedRowsReserveAHeadingAboveEveryGroup() {
        int[] rows = CameraControls.groupedRows(TOP, 300, 4, 0, 0, 1, 2);
        assertEquals(TOP + CameraControls.HEADING, rows[0]);
        assertTrue(rows[2] - (rows[1] + 20) >= CameraControls.HEADING);
        assertTrue(rows[3] - (rows[2] + 20) >= CameraControls.HEADING);
    }
}
