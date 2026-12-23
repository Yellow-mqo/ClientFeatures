package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraCaptureTest {
    @Test public void everyTileMeetsItsNeighbourWithoutChangingTheViewport() {
        for (double scale : new double[] {1.25, 1.5, 2, 3, 4}) {
            int viewport = 854; double edge = 2 / scale - 1;
            assertEquals(1, scale * edge + CameraTiles.yaw(scale, 0, viewport), 1e-12);
            assertEquals(-1, scale * edge + CameraTiles.yaw(scale, viewport, viewport), 1e-12);
            assertEquals(1, scale * edge - CameraTiles.pitch(scale, 0, viewport), 1e-12);
            assertEquals(-1, scale * edge - CameraTiles.pitch(scale, viewport, viewport), 1e-12);
        }
        assertFalse(CameraCaptureRenderer.active());
    }
    @Test public void fractionalScaleAndPartialTilesDoNotInsertBlackPixels() throws Exception {
        for (int scale : new int[] {100, 125, 150, 200, 300, 400}) {
            CameraSettings settings = new CameraSettings(); settings.scale = scale;
            CameraGeometry geometry = new CameraGeometry(7, 5, settings, 4);
            try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
                fill(raster, 3, 2);
                BufferedImage image = encode(raster, geometry, settings);
                assertEquals(geometry.outputWidth, image.getWidth()); assertEquals(geometry.outputHeight, image.getHeight());
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
                    assertEquals("倍率" + scale + "の端の画素", color(x, y), image.getRGB(x, y) & 0xFFFFFF);
            }
        }
    }
    @Test public void streamingPngContainsOnlyRequestedOpaqueBlackBarsAndAppliesExposure() throws Exception {
        CameraSettings settings = new CameraSettings(); settings.aspect = 5; settings.barMode = 1; settings.exposure = 100;
        CameraGeometry geometry = new CameraGeometry(160, 90, settings, 8192);
        try (CameraRaster raster = new CameraRaster(160, 90)) {
            fill(raster, 53, 17); BufferedImage image = encode(raster, geometry, settings);
            assertEquals(0xFF000000, image.getRGB(0, 45));
            int sourceX = geometry.crop[0] + 10, sourceY = 40, expected = color(sourceX, sourceY);
            assertEquals(CameraExposure.adjust(expected >> 16 & 255, expected >> 8 & 255, expected & 255, settings.gain()),
                image.getRGB(geometry.contentX + 10, sourceY) & 0xFFFFFF);
        }
    }
    @Test public void brightExposureKeepsColorAndWhiteDetailInSavedPng() throws Exception {
        CameraSettings settings = new CameraSettings();
        settings.exposure = 100;
        int[] pixels = {0xF0A050, 0xD0D0D0, 0xE8E8E8, 0xFFFFFF, 0};
        CameraGeometry geometry = new CameraGeometry(pixels.length, 1, settings, 8192);
        try (CameraRaster raster = new CameraRaster(pixels.length, 1)) {
            raster.tile(0, 0, pixels.length, 1, pixels, pixels.length);
            BufferedImage output = encode(raster, geometry, settings);
            assertEquals(0xF6C593, output.getRGB(0, 0) & 0xFFFFFF);
            assertTrue((output.getRGB(1, 0) & 255) < (output.getRGB(2, 0) & 255));
            assertTrue((output.getRGB(2, 0) & 255) < (output.getRGB(3, 0) & 255));
            assertEquals(0xFF000000, output.getRGB(4, 0));
        }
    }

    @Test public void multiplePngDataBlocksAndDownsamplingDecodeCorrectly() throws Exception {
        CameraSettings settings = new CameraSettings(); settings.scale = 50;
        CameraGeometry geometry = new CameraGeometry(853, 481, settings, 8192);
        try (CameraRaster raster = new CameraRaster(853, 481)) {
            fill(raster, 200, 100); BufferedImage image = encode(raster, geometry, settings);
            assertEquals(427, image.getWidth()); assertEquals(241, image.getHeight());
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) assertTrue((image.getRGB(x, y) & 255) > 0);
        }
    }
    @Test public void temporaryRasterIsRemovedWhenItIsClosed() throws Exception {
        CameraRaster raster = new CameraRaster(1, 1); java.lang.reflect.Field field = CameraRaster.class.getDeclaredField("file"); field.setAccessible(true);
        java.nio.file.Path file = (java.nio.file.Path) field.get(raster); assertTrue(Files.exists(file)); raster.close(); assertFalse(Files.exists(file));
    }
    @Test public void navigationSpeedsAndRecordedViewsStaySeparateFromPhotoPresets() {
        CameraProfiles profiles = new CameraProfiles(); profiles.navigation.movement = 0.25; profiles.navigation.look = 0.1;
        profiles.positions.add(new CameraPositions.Position("ホーム", "local:鉄道", 0, 12.25, 64.5, -20, 40.5, -15));
        profiles.apply(0); assertEquals(0.25, profiles.navigation.movement, 0); assertEquals(1, profiles.positions.entries.size());
        CameraProfiles loaded = CameraProfiles.read(profiles.properties()); assertEquals(0.1, loaded.navigation.look, 0);
        CameraPositions.Position position = loaded.positions.entries.get(0); assertEquals("ホーム", position.name); assertEquals(12.25, position.x, 0);
        assertEquals(40.5, position.yaw, 0); assertEquals(-15, position.pitch, 0);
        assertEquals(1, loaded.positions.matching("local:鉄道", 0).size()); assertTrue(loaded.positions.matching("local:別のワールド", 0).isEmpty());
        assertTrue(loaded.positions.matching("local:鉄道", -1).isEmpty());
        Properties noPresets = profiles.properties(); noPresets.remove("camera.presets.count"); assertEquals(1, CameraProfiles.read(noPresets).positions.entries.size());
    }
    @Test public void horizontalMovementDoesNotChangeHeightAtAnyPitchAndSpeedIsAdjustable() {
        for (double pitch : new double[] {-90, -45, 0, 45, 90}) {
            CameraMotion motion = new CameraMotion(); motion.y = 40; motion.pitch = pitch;
            motion.move(1, 1, 0, 0.1, 0.25); assertEquals(40, motion.y, 0);
            assertEquals(0.025, Math.hypot(motion.x, motion.z), 1e-9);
            motion.move(0, 0, -1, 0.1, 0.25); assertEquals(39.975, motion.y, 1e-9);
        }
        CameraMotion normal = new CameraMotion(), precise = new CameraMotion(); normal.look(100, 50, 0.5, false, 1); precise.look(100, 50, 0.5, false, 0.1);
        assertEquals(normal.yaw * 0.1, precise.yaw, 1e-9); assertEquals(normal.pitch * 0.1, precise.pitch, 1e-9);
    }
    @Test public void invalidPositionRecordsAreIgnoredAndNamesAreUniquePerWorld() {
        CameraPositions positions = new CameraPositions();
        positions.add(new CameraPositions.Position("位置", "world", 0, 0, 64, 0, 0, 0));
        positions.add(new CameraPositions.Position("位置", "world", 0, 1, 64, 1, 0, 0));
        assertNotEquals(positions.entries.get(0).name, positions.entries.get(1).name);
        Properties values = new Properties(); positions.write(values); values.setProperty("camera.position.0.x", "NaN");
        assertEquals(1, CameraPositions.read(values).entries.size());
    }
    private static BufferedImage encode(CameraRaster raster, CameraGeometry geometry, CameraSettings settings) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); CameraPng.write(output, raster, geometry, settings);
        return ImageIO.read(new java.io.ByteArrayInputStream(output.toByteArray()));
    }
    private static int color(int x, int y) { return (x * 37 & 255) << 16 | (y * 59 & 255) << 8 | 127; }
    private static void fill(CameraRaster raster, int stepX, int stepY) throws Exception {
        for (int bottom = 0; bottom < raster.height; bottom += stepY) for (int left = 0; left < raster.width; left += stepX) {
            int width = Math.min(stepX, raster.width - left), height = Math.min(stepY, raster.height - bottom); int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) pixels[y * width + x] = color(left + x, raster.height - 1 - bottom - y);
            raster.tile(left, bottom, width, height, pixels, width);
        }
    }
}
