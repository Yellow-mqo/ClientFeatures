package jp.yellowmqo.clientfeatures.fixes;

import org.junit.Test;
import static org.junit.Assert.*;

/** クロスヘアの平行移動量が、十字の中心を実際の画面中央へ合わせることを確認します。 */
public class CenteredCrosshairTest {
    /** GUIの大きさはScaledResolutionと同じく、実際の大きさをGUI倍率で割って切り上げます。 */
    private static int scaled(int display, int scale) { return (int) Math.ceil(display / (double) scale); }

    /** 平行移動後の十字の中心(実際のpx)です。標準の位置(GUIの幅 / 2 - 7)に移動量を足し、画像内の7.5を加えます。 */
    private static double center(int display, int scale) {
        int size = scaled(display, scale);
        return (size / 2 - 7 + CenteredCrosshair.offset(display, size, scale) + CenteredCrosshair.CROSS_CENTER) * scale;
    }

    @Test public void fullHdMovesTheCrossLeftAndUpByHalfAGuiPixel() {
        // 1920x1080・GUI倍率2: 標準では中心が(962, 542)になり、右下へ2 pxずれます。
        assertEquals(-0.5, CenteredCrosshair.offset(1920, 960, 2), 0);
        assertEquals(-0.5, CenteredCrosshair.offset(1080, 540, 2), 0);
        assertEquals(960, center(1920, 2), 0);
        assertEquals(540, center(1080, 2), 0);
    }

    @Test public void alreadyCenteredSizesStayInPlace() {
        // GUIの幅が奇数で割り切れるときは、標準の位置がすでに中央です。
        assertEquals(0, CenteredCrosshair.offset(854, 427, 2), 0);
        assertEquals(0, CenteredCrosshair.offset(481, 481, 1), 0);
    }

    /** 実際の大きさとGUI倍率の組み合わせのすべてで、中央とのずれは丸めによる1/4 GUI pxの半分までに収まります。 */
    @Test public void everySizeAndScaleIsCenteredWithinTheQuarterPixelGrid() {
        for (int scale = 1; scale <= 6; scale++) for (int display = 320; display <= 4000; display++) {
            double error = Math.abs(center(display, scale) - display / 2.0);
            assertTrue(display + "/" + scale + ": " + error, error <= scale / 8.0 + 1e-9);
            double move = CenteredCrosshair.offset(display, scaled(display, scale), scale);
            // 標準の描画は中央より右下にしかずれないため、移動は左上へ1 GUI px以内です(1/4 px単位に丸めた結果を含みます)。
            assertTrue(display + "/" + scale + ": " + move, move <= 0 && move >= -1);
            assertEquals(0, (move * 4) % 1, 0);
        }
    }
}
