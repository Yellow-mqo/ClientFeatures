package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * シャッターブレで、取り込んだそばから順に合成しても、まとめて合成した結果と同じになることを確かめます。
 * 以前は全フレームをメモリにためるため枚数を絞り、遅いシャッターでは0.1秒おきの取り込みになって段々の像が出ていました。
 */
public class CameraShutterStreamTest {
    private static final int WIDTH = 160, HEIGHT = 48;

    private static int[] frame(int left) {
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 12; y < 36; y++) for (int x = Math.max(0, left); x < Math.min(WIDTH, left + 20); x++)
            pixels[y * WIDTH + x] = ((x - left) / 4 + y / 4) % 2 == 0 ? 0xF0A060 : 0x603020;
        return pixels;
    }

    @Test public void streamedFramesMatchTheBatchResult() throws Exception {
        List<CameraShutterCapture.Frame> frames = new ArrayList<>();
        for (int i = 0; i < 12; i++) frames.add(new CameraShutterCapture.Frame(i * 100_000_000L, frame(10 + i * 9)));
        int[] expected = new int[WIDTH * HEIGHT], actual = new int[expected.length];
        try (CameraRaster raster = new CameraShutterBlur(WIDTH, HEIGHT).render(frames, 1)) { read(raster, expected); }
        try (CameraShutterStream stream = new CameraShutterStream(WIDTH, HEIGHT, 1)) {
            for (CameraShutterCapture.Frame frame : frames) {
                int[] buffer;
                // 空きがなければ合成が追いつくまで待ちます(撮影では見送ります)。
                while ((buffer = stream.acquire()) == null) Thread.sleep(1);
                System.arraycopy(frame.pixels, 0, buffer, 0, buffer.length);
                stream.submit(frame.time, buffer);
            }
            assertEquals(frames.size(), stream.submitted());
            try (CameraRaster raster = stream.finish()) { read(raster, actual); }
        }
        assertArrayEquals(expected, actual);
    }

    @Test public void capturingWaitsWhenAllBuffersAreInUse() {
        try (CameraShutterStream stream = new CameraShutterStream(new CameraShutterBlur(WIDTH, HEIGHT), WIDTH, HEIGHT, 1, 2)) {
            assertNotNull(stream.acquire());
            assertNotNull(stream.acquire());
            // 使い回す配列が尽きたら、新しく確保せずに取り込みを見送ります。
            assertNull(stream.acquire());
        }
    }

    @Test public void spareBuffersAreSpreadOverTheRemainingExposure() {
        // 合成が追いつかなくても、残りの配列で露光の終わりまで均等に取り込みます。
        assertEquals(100_000_000L, CameraShutterStream.spacing(1_000_000_000L, 10));
        assertEquals(0L, CameraShutterStream.spacing(-5, 3));
        assertEquals(Long.MAX_VALUE, CameraShutterStream.spacing(1_000_000_000L, 0));
        // 1080pでも、以前と同じメモリの範囲でためておけます。
        assertTrue(CameraShutterStream.buffers(1920, 1080) >= 19);
        assertEquals(CameraShutterStream.BUFFERS, CameraShutterStream.buffers(7680, 4320));
    }

    @Test public void finishingWithoutFramesFails() {
        try (CameraShutterStream stream = new CameraShutterStream(WIDTH, HEIGHT, 1)) {
            try { stream.finish(); fail(); } catch (IllegalStateException expected) { } catch (java.io.IOException unexpected) { fail(); }
        }
    }

    @Test public void captureDoesNotKeepEveryFrame() throws Exception {
        // 取り込み側が全フレームを保持せず、合成へ順に渡すことを確かめます。
        java.lang.reflect.Field[] fields = CameraShutterCapture.class.getDeclaredFields();
        for (java.lang.reflect.Field field : fields) {
            assertNotEquals("spacing", field.getName());
            assertNotEquals("frames", field.getName());
        }
    }

    private static void read(CameraRaster raster, int[] target) throws java.io.IOException {
        int[] row = new int[WIDTH];
        for (int y = 0; y < HEIGHT; y++) {
            raster.read(0, y, WIDTH, row);
            System.arraycopy(row, 0, target, y * WIDTH, WIDTH);
        }
    }
}
