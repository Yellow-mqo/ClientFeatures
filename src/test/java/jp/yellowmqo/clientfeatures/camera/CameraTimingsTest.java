package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraTimingsTest {
    @Test public void summaryListsPhasesInOrderWithRepeatCounts() {
        CameraTimings timings = new CameraTimings("撮影");
        timings.add("描画", 2_000_000); timings.add("読み出し", 1_000_000); timings.add("描画", 3_000_000);
        timings.note("シェーダーあり");
        String summary = timings.summary();
        assertTrue(summary, summary.startsWith("撮影: 合計 "));
        assertTrue(summary, summary.contains(" / 描画 5 ms (2回) / 読み出し 1 ms"));
        assertTrue(summary, summary.endsWith("[シェーダーあり]"));
    }

    @Test public void measuringIsSkippedWithoutTimings() {
        assertEquals(0L, CameraTimings.now(null));
        CameraTimings.add(null, "描画", 0L);
    }

    @Test public void pngWriteRecordsEachStageWithoutChangingTheImage() throws Exception {
        CameraSettings settings = new CameraSettings();
        CameraGeometry geometry = new CameraGeometry(64, 32, settings, 16384);
        try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            int[] pixels = new int[raster.width * raster.height];
            for (int i = 0; i < pixels.length; i++) pixels[i] = i * 97;
            raster.tile(0, 0, raster.width, raster.height, pixels, raster.width);
            ByteArrayOutputStream plain = new ByteArrayOutputStream(), timed = new ByteArrayOutputStream();
            CameraPng.write(plain, raster, geometry, settings);
            CameraTimings timings = new CameraTimings("保存");
            CameraPng.write(timed, raster, geometry, settings, timings);
            assertArrayEquals(plain.toByteArray(), timed.toByteArray());
            String summary = timings.summary();
            for (String phase : new String[] {"帯の完成待ち", "画素の変換と絞り込み(並列・合計)", "圧縮(並列・合計)", "ファイルへの書き込み"})
                assertTrue(summary, summary.contains(phase));
        }
    }
}
