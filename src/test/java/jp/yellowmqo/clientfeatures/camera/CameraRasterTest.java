package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraRasterTest {
    // 別のスレッドで書き出した分割画像も、その場で書いた場合と同じ画素として読み出せます。
    @Test public void laterTilesReadBackTheSamePixels() throws Exception {
        int width = 517, height = 263, tileWidth = 128, tileHeight = 96;
        Random random = new Random(7);
        int[] source = new int[width * height];
        for (int i = 0; i < source.length; i++) source[i] = random.nextInt();
        try (CameraRaster now = new CameraRaster(width, height); CameraRaster later = new CameraRaster(width, height)) {
            for (int bottom = 0; bottom < height; bottom += tileHeight) for (int left = 0; left < width; left += tileWidth) {
                int w = Math.min(tileWidth, width - left), h = Math.min(tileHeight, height - bottom);
                int[] pixels = new int[w * h];
                for (int y = 0; y < h; y++) System.arraycopy(source, (bottom + y) * width + left, pixels, y * w, w);
                now.tile(left, bottom, w, h, pixels, w);
                later.tileLater(left, bottom, w, h, pixels);
            }
            int[] expected = new int[width], actual = new int[width];
            for (int top = 0; top < height; top++) {
                now.read(0, top, width, expected); later.read(0, top, width, actual);
                assertArrayEquals("行 " + top, expected, actual);
            }
        }
    }

    // PNGの作成は、書き出し待ちの分割画像を待ってから読み始めます。
    @Test public void pngWaitsForPendingTiles() throws Exception {
        CameraSettings settings = new CameraSettings(); settings.scale = 200;
        CameraGeometry geometry = new CameraGeometry(320, 180, settings, 16384);
        Random random = new Random(3);
        try (CameraRaster now = new CameraRaster(geometry.renderWidth, geometry.renderHeight);
             CameraRaster later = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            int tile = 100;
            for (int bottom = 0; bottom < now.height; bottom += tile) for (int left = 0; left < now.width; left += tile) {
                int w = Math.min(tile, now.width - left), h = Math.min(tile, now.height - bottom);
                int[] pixels = new int[w * h];
                for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt(0x1000000);
                now.tile(left, bottom, w, h, pixels, w);
                later.tileLater(left, bottom, w, h, pixels);
            }
            ByteArrayOutputStream expected = new ByteArrayOutputStream(), actual = new ByteArrayOutputStream();
            CameraPng.write(expected, now, geometry, settings);
            CameraPng.write(actual, later, geometry, settings);
            assertArrayEquals(expected.toByteArray(), actual.toByteArray());
        }
    }

    // 範囲外の分割画像は、書き出しを始める前に断ります。
    @Test(expected = IllegalArgumentException.class)
    public void laterTileOutsideTheImageIsRejected() throws Exception {
        try (CameraRaster raster = new CameraRaster(10, 10)) { raster.tileLater(5, 5, 6, 5, new int[30]); }
    }
}
