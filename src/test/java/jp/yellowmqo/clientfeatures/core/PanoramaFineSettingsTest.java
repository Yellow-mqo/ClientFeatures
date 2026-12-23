package jp.yellowmqo.clientfeatures.core;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.title.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PanoramaFineSettingsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void initialPanoramaDefaultsAreCustomizableAndSpeedUsesFivePercentSteps() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "new.properties"));
        TitleCanvasSettings.setEnabled(true);
        TitleSettings.load();
        assertEquals(TitleSettings.DEFAULT_PANORAMA, TitleSettings.panorama); assertTrue(TitleSettings.horizontal);
        assertEquals(0, TitleSettings.blur, 0); assertEquals(1, TitleSettings.speed, 0);
        assertTrue(PanoramaView.active());
        TitleSettings.blur = 1.2; TitleSettings.speed = 1.05; TitleSettings.horizontal = false; TitleSettings.save();
        TitleSettings.load();
        assertEquals(TitleSettings.DEFAULT_PANORAMA, TitleSettings.panorama); assertEquals(1.2, TitleSettings.blur, 0);
        assertEquals(1.05, TitleSettings.speed, 0); assertFalse(TitleSettings.horizontal);
        assertEquals(0.95, TitleSettings.normalizeSpeed(0.95), 0);
        assertEquals(1.05, TitleSettings.normalizeSpeed(1.03), 0);
        TitleSettings.panorama = ""; TitleSettings.image = "";
        assertEquals("default", TitleSettings.panoramaSource()); assertTrue(PanoramaView.active());
        TitleSettings.image = "custom.png"; assertFalse(PanoramaView.active());
    }
    @Test public void decimalSettingsPersistAndLegacyIntegersRemainReadable() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        Properties old = new Properties(); old.setProperty("titlecanvas.background.blur", "7"); UnifiedConfig.update("titlecanvas.background", old);
        TitleSettings.load(); assertEquals(7, TitleSettings.blur, 0); assertEquals(1, TitleSettings.speed, 0);
        TitleSettings.blur = 0.3; TitleSettings.speed = 2.7; TitleSettings.save();
        TitleSettings.blur = 0; TitleSettings.speed = 0; TitleSettings.load();
        assertEquals(0.3, TitleSettings.blur, 0); assertEquals(2.7, TitleSettings.speed, 0);
        assertEquals(0, TitleSettings.normalizeBlur(-1), 0); assertEquals(20, TitleSettings.normalizeBlur(99), 0);
        assertEquals(0, TitleSettings.normalizeBlur(Double.NaN), 0); assertEquals(1, TitleSettings.normalizeSpeed(Double.POSITIVE_INFINITY), 0);
        assertEquals(0.2, TitleSettings.normalizeBlur(0.24), 0); assertEquals(5, TitleSettings.normalizeSpeed(9), 0);
    }
    @Test public void motionSupportsStopAndSpeedChangesWithoutResettingAngle() {
        PanoramaMotion motion = new PanoramaMotion();
        assertEquals(0, motion.advance(0, 1), 0);
        assertEquals(1, motion.advance(50000000, 1), 0);
        assertEquals(3, motion.advance(100000000, 2), 0);
        assertEquals(3, motion.advance(150000000, 0), 0);
        assertEquals(3.1, motion.advance(200000000, 0.1), 0.00001);
        assertEquals(8.1, motion.advance(9999999999L, 1), 0.00001);
    }
    @Test public void blurPreservesResolutionAndSupportsSubtleChanges() throws Exception {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 32; y++) for (int x = 16; x < 32; x++) image.setRGB(x, y, 0xFFFFFF);
        BufferedImage[] source = {image}; assertSame(source, ImageBlur.apply(source, 0));
        BufferedImage a = ImageBlur.apply(source, 0.1)[0], b = ImageBlur.apply(source, 0.2)[0];
        assertEquals(32, a.getWidth()); assertEquals(32, a.getHeight());
        assertTrue((a.getRGB(15, 16) & 255) > 0);
        assertTrue((b.getRGB(15, 16) & 255) > (a.getRGB(15, 16) & 255));
        assertEquals(0, image.getRGB(15, 16) & 255);
        for (double strength : new double[] {0.1, 0.2, 1, 7.3, 20}) {
            float[] kernel = ImageBlur.kernel(strength); double sum = 0;
            for (int i = 0; i < kernel.length; i++) { sum += kernel[i]; assertEquals(kernel[i], kernel[kernel.length - i - 1], 0); }
            assertEquals(1, sum, 0.00001);
        }
    }
    @Test public void cubePaddingUsesAdjacentFacesAndBlendsAcrossEdges() throws Exception {
        int size = 16; int[][] faces = new int[6][size * size];
        for (int i = 0; i < 6; i++) Arrays.fill(faces[i], i);
        int[][] adjacent = {{1,3,4,5},{2,0,4,5},{3,1,4,5},{0,2,4,5},{1,3,2,0},{1,3,0,2}};
        for (int i = 0; i < 6; i++) {
            assertEquals(i, ImageBlur.sample(faces, size, i, 8, 8));
            assertEquals(adjacent[i][0], ImageBlur.sample(faces, size, i, size, 8));
            assertEquals(adjacent[i][1], ImageBlur.sample(faces, size, i, -1, 8));
            assertEquals(adjacent[i][2], ImageBlur.sample(faces, size, i, 8, -1));
            assertEquals(adjacent[i][3], ImageBlur.sample(faces, size, i, 8, size));
        }
        BufferedImage[] source = new BufferedImage[6];
        for (int i = 0; i < 6; i++) {
            source[i] = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            if (i == 1) for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) source[i].setRGB(x, y, 0xFFFFFF);
        }
        BufferedImage[] result = ImageBlur.apply(source, 1);
        assertEquals(6, result.length); assertTrue((result[0].getRGB(size - 1, 8) & 255) > 0);
        assertTrue((result[1].getRGB(0, 8) & 255) < 255);
        assertEquals(0, source[0].getRGB(size - 1, 8) & 255);
    }
}
