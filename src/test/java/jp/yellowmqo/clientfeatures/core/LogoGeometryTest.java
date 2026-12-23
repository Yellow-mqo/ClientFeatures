package jp.yellowmqo.clientfeatures.core;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class LogoGeometryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void rendersCustomLogoAtNativeSizeIncludingRectanglesAndOddDimensions() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties"));
        for (int[] size : new int[][] {{256, 256}, {512, 128}, {127, 65}}) {
            String filename = "logo" + size[0] + ".png";
            File image = new File(temporary.getRoot(), "config/clientfeatures/dawncanvas/" + filename);
            ImageIO.write(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB), "png", image);
            Theme.save(true, Theme.defaults(), new Appearance(filename, "", Appearance.defaults().memory()));
            Theme.resolveString("logoTexture", "original");
            assertEquals(size[0], LogoGeometry.x(576) - LogoGeometry.x(64), 0);
            assertEquals(size[1], LogoGeometry.y(496) - LogoGeometry.y(-16), 0);
            assertEquals(320 - size[0] / 2, LogoGeometry.x(64), 0);
            assertEquals(240 - size[1] / 2, LogoGeometry.y(-16), 0);
            assertEquals(Math.round(LogoGeometry.x(64)), LogoGeometry.x(64), 0);
        }
        Theme.save(false, Theme.defaults());
        assertOriginal();
    }

    @Test public void originalAndMissingImagesKeepForgeLayout() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties"));
        assertOriginal();
        Theme.save(true, Theme.defaults(), new Appearance("missing.png", "", Appearance.defaults().memory()));
        Theme.resolveString("logoTexture", "original");
        assertOriginal();
    }

    private void assertOriginal() {
        assertEquals(64, LogoGeometry.x(64), 0);
        assertEquals(576, LogoGeometry.x(576), 0);
        assertEquals(-16, LogoGeometry.y(-16), 0);
        assertEquals(496, LogoGeometry.y(496), 0);
    }
}
