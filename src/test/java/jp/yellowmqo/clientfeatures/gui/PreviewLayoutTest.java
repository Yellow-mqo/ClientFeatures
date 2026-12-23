package jp.yellowmqo.clientfeatures.gui;

import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewLayoutTest {
    @Test public void smallWindowsUseSeparateScreenAndInlinePanelsStayAboveFooter() {
        for (int height : new int[] {240, 270, 319, 320, 404, 480, 720}) {
            if (height < 320) {
                assertFalse(PreviewLayout.inline(height));
                assertTrue(PreviewLayout.screenHeight(height) >= 150);
                assertTrue(50 + PreviewLayout.screenHeight(height) < height - 28);
            } else {
                assertTrue(PreviewLayout.inline(height));
                assertTrue(PreviewLayout.inlineHeight(height) >= 60);
                assertTrue(170 + PreviewLayout.inlineHeight(height) < height - 43);
            }
        }
    }
    @Test public void fitsWideTallSquareAndTinyImagesInsidePreviewWithoutStretching() {
        for (int[] image : new int[][] {{256, 256}, {2048, 1}, {1, 2048}, {512, 128}, {1, 1}, {127, 65}}) {
            for (int height : new int[] {35, 122, 228}) {
                int[] fit = PreviewLayout.fit(image[0], image[1], 5, 217, 150, height);
                assertTrue(fit[0] >= 5); assertTrue(fit[1] >= 217);
                assertTrue(fit[0] + fit[2] <= 155); assertTrue(fit[1] + fit[3] <= 217 + height);
                assertTrue(fit[2] <= image[0]); assertTrue(fit[3] <= image[1]);
                double scale = Math.min(1, Math.min(150.0 / image[0], height / (double) image[1]));
                assertTrue(Math.abs(fit[2] - image[0] * scale) <= 1);
                assertTrue(Math.abs(fit[3] - image[1] * scale) <= 1);
            }
        }
    }
}
