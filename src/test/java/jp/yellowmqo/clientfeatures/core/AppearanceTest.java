package jp.yellowmqo.clientfeatures.core;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import net.minecraft.util.ResourceLocation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AppearanceTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private void initialize() { Theme.initialize(new File(temporary.getRoot(), "config/clientfeatures.properties")); }

    @Test public void persistsImagesAndMemoryColorsAcrossToggleAndReload() throws Exception {
        initialize();
        Theme.save(true, Theme.defaults(), new Appearance("logo.png", "forge.gif", new int[] {1, 2, 3}));
        Theme.save(false, Theme.defaults());
        initialize();
        assertEquals("logo.png", Theme.appearance().logo);
        assertEquals("forge.gif", Theme.appearance().forge);
        assertArrayEquals(new int[] {1, 2, 3}, Theme.appearance().memory());
        assertEquals(0x78CB34, Theme.memoryColor(0x78CB34));
        Theme.save(true, Theme.defaults());
        Theme.fontColor("Memory Used / Total", 0);
        assertEquals(1, Theme.memoryColor(0x78CB34));
        assertEquals(2, Theme.memoryColor(0xE6E84A));
        assertEquals(3, Theme.memoryColor(0xE42F2F));
        Theme.fontColor("100 MB / 1000 MB", 0);
        assertEquals(0x78CB34, Theme.memoryColor(0x78CB34));
    }

    @Test public void createsConfigFolderAndLoadsLocalImageThroughMinecraftIdentifier() throws Exception {
        initialize();
        File folder = new File(temporary.getRoot(), "config/clientfeatures/dawncanvas");
        assertTrue(folder.isDirectory());
        Files.write(new File(folder, "Logo.PNG").toPath(), image(0x80123456));
        Theme.save(true, Theme.defaults(), new Appearance("Logo.PNG", "", Appearance.defaults().memory()));
        String identifier = Theme.resolveString("logoTexture", "original");
        assertNotEquals("original", identifier);
        try (InputStream input = StartupAssets.open(new ResourceLocation(identifier))) {
            assertNotNull(input);
            assertEquals(0x80123456, ImageIO.read(input).getRGB(0, 0));
        }
        Theme.save(false, Theme.defaults());
        assertNull(StartupAssets.open(new ResourceLocation(identifier)));
        assertEquals("original", Theme.resolveString("logoTexture", "original"));
    }

    @Test public void missingImageUsesDefaultEvenWhenOldResourceFolderContainsImage() throws Exception {
        initialize();
        File oldFolder = temporary.newFolder("resources", "assets", "dawncanvas");
        Files.write(new File(oldFolder, "logo.png").toPath(), image(0xFF123456));
        Theme.save(true, Theme.defaults(), new Appearance("logo.png", "", Appearance.defaults().memory()));
        assertFalse(StartupAssets.available("logo.png"));
        assertEquals("original", Theme.resolveString("logoTexture", "original"));
    }

    @Test public void rejectsExternalPathsAndResourcePackIdentifiers() {
        for (String value : new String[] {"../logo.png", "folder/../../logo.png", "dawncanvas:logo.png", "https://example.com/logo.png", "C:/logo.png", "/logo.png", "logo.jpg"}) {
            assertFalse(value, StartupAssets.valid(value));
        }
        assertTrue(StartupAssets.valid("logo.png"));
        assertTrue(StartupAssets.valid("画像/ロゴ.PNG"));
        assertTrue(StartupAssets.valid("folder/forge.gif"));
    }

    @Test public void corruptImageFallsBackWithoutChangingSavedFilename() throws Exception {
        initialize();
        Files.write(new File(temporary.getRoot(), "config/clientfeatures/dawncanvas/broken.png").toPath(), new byte[] {1, 2, 3});
        Theme.save(true, Theme.defaults(), new Appearance("broken.png", "", Appearance.defaults().memory()));
        assertEquals("original", Theme.resolveString("logoTexture", "original"));
        assertEquals("broken.png", Theme.appearance().logo);
    }

    private byte[] image(int argb) throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, argb);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
