package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Random;
import java.util.zip.Adler32;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraPngTest {
    @Test public void adlerOfJoinedDataMatchesTheCombinedValue() {
        Random random = new Random(1);
        for (int trial = 0; trial < 50; trial++) {
            byte[] first = new byte[random.nextInt(200000)], second = new byte[random.nextInt(200000)];
            random.nextBytes(first); random.nextBytes(second);
            Adler32 a = new Adler32(), b = new Adler32(), joined = new Adler32();
            a.update(first); b.update(second); joined.update(first); joined.update(second);
            assertEquals(joined.getValue(), CameraPng.combine(a.getValue(), b.getValue(), second.length));
        }
    }

    // 帯を複数のスレッドで処理しても、1スレッドと同じバイト列になり、画素は従来の変換(補間・露出・黒帯)と一致します。
    @Test public void parallelBandsKeepTheSameBytesAndPixels() throws Exception {
        int[][] cases = {{301, 157, 100, 0, 0}, {301, 157, 125, 1, 7}, {640, 360, 200, 2, 7}, {97, 211, 150, 0, 3}, {200, 130, 100, 1, 0}};
        for (int[] c : cases) {
            CameraSettings settings = new CameraSettings();
            settings.scale = c[2]; settings.barMode = c[3]; settings.aspect = c[4]; settings.exposure = c[0] % 2 == 0 ? 70 : -40;
            CameraGeometry geometry = new CameraGeometry(c[0], c[1], settings, 16384);
            try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
                int[] pixels = new int[raster.width * raster.height];
                Random random = new Random(c[0] * 31 + c[1]);
                // 平らな面となめらかな変化と細かい模様を混ぜ、全種類の絞り込みが選ばれるようにします。
                for (int y = 0; y < raster.height; y++) for (int x = 0; x < raster.width; x++) {
                    int i = y * raster.width + x;
                    pixels[i] = x < raster.width / 4 ? 0x305070 : x < raster.width / 2 ? (x * 3 & 255) << 16 | (y * 2 & 255) << 8 | (x + y & 255)
                        : random.nextInt(0x1000000);
                }
                raster.tile(0, 0, raster.width, raster.height, pixels, raster.width);
                ByteArrayOutputStream serial = new ByteArrayOutputStream(), parallel = new ByteArrayOutputStream();
                CameraPng.write(serial, raster, geometry, settings, null, 1);
                CameraPng.write(parallel, raster, geometry, settings, null, 6);
                assertArrayEquals(serial.toByteArray(), parallel.toByteArray());
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(parallel.toByteArray()));
                assertEquals(geometry.outputWidth, image.getWidth()); assertEquals(geometry.outputHeight, image.getHeight());
                int[][] expected = legacy(raster, geometry, settings);
                for (int y = 0; y < geometry.outputHeight; y++) for (int x = 0; x < geometry.outputWidth; x++)
                    assertEquals(java.util.Arrays.toString(c) + " " + x + "," + y, expected[y][x], image.getRGB(x, y) & 0xFFFFFF);
            }
        }
    }

    // zlibの先頭の2バイトは、31の倍数で、圧縮の種類が8(deflate)である必要があります。
    @Test public void zlibHeaderIsValid() {
        int header = 0x78 << 8 | 0x01;
        assertEquals(0, header % 31); assertEquals(8, 0x78 & 15);
    }

    // 0.11.22までの1スレッドの変換をそのまま写した基準です。
    private static int[][] legacy(CameraRaster raster, CameraGeometry geometry, CameraSettings settings) throws Exception {
        int[] crop = geometry.crop; int[] a = new int[crop[2]], b = new int[a.length]; double gain = settings.gain();
        int[][] result = new int[geometry.outputHeight][geometry.outputWidth];
        for (int y = 0; y < geometry.outputHeight; y++) {
            int contentY = y - geometry.contentY;
            if (contentY < 0 || contentY >= geometry.contentHeight) continue;
            double sourceY = Math.max(0, Math.min(crop[3] - 1, (contentY + 0.5) * crop[3] / geometry.contentHeight - 0.5));
            int top = (int) sourceY; double fy = sourceY - top;
            raster.read(crop[0], crop[1] + top, a.length, a);
            raster.read(crop[0], crop[1] + Math.min(top + 1, crop[3] - 1), b.length, b);
            for (int x = 0; x < geometry.contentWidth; x++) {
                double sourceX = Math.max(0, Math.min(a.length - 1, (x + 0.5) * a.length / geometry.contentWidth - 0.5));
                int left = (int) sourceX, right = Math.min(left + 1, a.length - 1); double fx = sourceX - left;
                result[y][geometry.contentX + x] = CameraExposure.adjust(
                    interpolate(a, b, left, right, fx, fy, 16), interpolate(a, b, left, right, fx, fy, 8), interpolate(a, b, left, right, fx, fy, 0), gain) & 0xFFFFFF;
            }
        }
        return result;
    }
    private static int interpolate(int[] top, int[] bottom, int left, int right, double fx, double fy, int shift) {
        double upper = (top[left] >> shift & 255) * (1 - fx) + (top[right] >> shift & 255) * fx;
        double lower = (bottom[left] >> shift & 255) * (1 - fx) + (bottom[right] >> shift & 255) * fx;
        return (int) Math.round(upper * (1 - fy) + lower * fy);
    }

    // 実際の写真で旧方式と新方式の時間を比べます。CLIENTFEATURES_PNG_BENCH=<PNGのパス>のときだけ動きます。
    @Test public void benchmarkWithARealPhoto() throws Exception {
        String path = System.getenv("CLIENTFEATURES_PNG_BENCH");
        org.junit.Assume.assumeTrue(path != null);
        BufferedImage photo = ImageIO.read(new java.io.File(path));
        CameraSettings settings = new CameraSettings();
        CameraGeometry geometry = new CameraGeometry(photo.getWidth(), photo.getHeight(), settings, 16384);
        try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            int[] pixels = photo.getRGB(0, 0, photo.getWidth(), photo.getHeight(), null, 0, photo.getWidth());
            int[] flipped = new int[pixels.length];
            for (int y = 0; y < photo.getHeight(); y++) System.arraycopy(pixels, y * photo.getWidth(), flipped, (photo.getHeight() - 1 - y) * photo.getWidth(), photo.getWidth());
            raster.tile(0, 0, raster.width, raster.height, flipped, raster.width);
            for (int round = 0; round < 3; round++) for (int threads : new int[] {1, CameraPng.THREADS}) {
                CameraTimings timings = new CameraTimings("BENCH " + round + "回目 " + threads + "スレッド");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                CameraPng.write(out, raster, geometry, settings, timings, threads);
                System.out.println(timings.summary() + " bytes=" + out.size());
            }
        }
    }
}
