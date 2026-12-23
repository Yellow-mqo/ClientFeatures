package jp.yellowmqo.clientfeatures.camera;

import java.nio.file.Paths;
import java.util.Calendar;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraSeriesTest {
    private static CameraSeries series() {
        Calendar time = Calendar.getInstance(); time.clear(); time.set(2026, Calendar.DECEMBER, 12, 5, 30, 0);
        return new CameraSeries("camera", time.getTime());
    }

    @Test public void shotsShareTheStartTimeAndGetSequentialNumbers() {
        CameraSeries series = series();
        assertEquals("camera_2026-12-12_05.30.00.000_001", series.claim(0));
        assertEquals("camera_2026-12-12_05.30.00.000_002", series.claim(1));
        assertEquals("camera_2026-12-12_05.30.00.000_1000", CameraSeries.name(series.base, 1000));
        // 連写ごとのフォルダーは、連写全体のフォルダーの中に、連番を除いた共通の名前で作ります。インターバル撮影は保存先の直下です。
        assertEquals("burst/camera_2026-12-12_05.30.00.000", series.folder());
        CameraSeries interval = new CameraSeries("インターバル撮影", false, "camera", new java.util.Date(0));
        assertEquals(interval.base, interval.folder());
    }

    // 停止しても、保存待ちや予約中の撮影が残っている間は知らせず、すべて終わったら1回だけ知らせます。
    @Test public void reportsOnceAfterStoppingAndSavingEverything() {
        CameraSeries series = series();
        series.reserve(); series.claim(0); series.unreserve();
        series.reserve(); series.claim(500_000_000L); series.unreserve();
        assertFalse(series.report());
        series.end();
        assertFalse("保存待ちが残っている", series.report());
        series.saved(Paths.get("screenshots", "a_001.png"));
        assertFalse(series.report());
        series.saved(Paths.get("screenshots", "a_002.png"));
        assertTrue(series.report());
        assertFalse("2回目は知らせない", series.report());
        assertTrue(series.success());
    }

    // 短いクリックでは連写が先に止まり、予約していた最初の1枚を撮ってから知らせます。
    @Test public void shortClickWaitsForTheReservedFirstShot() {
        CameraSeries series = series();
        series.reserve(); series.end();
        assertFalse(series.report());
        series.claim(0); series.unreserve();
        assertFalse(series.report());
        series.saved(Paths.get("a_001.png"));
        assertTrue(series.report());
    }

    @Test public void canceledReservationWithoutShotsStillReportsOnce() {
        CameraSeries series = series();
        series.reserve(); series.end(); series.unreserve();
        assertTrue(series.report());
        assertEquals("連写で保存した写真はありません", series.summary());
    }

    @Test public void summaryShowsRangeRateAndProblems() {
        CameraSeries series = series();
        for (int i = 0; i < 5; i++) series.claim(i * 250_000_000L);
        assertEquals(4, series.rate(), 1e-9);
        series.saved(Paths.get("screenshots", "camera_x", "camera_x_001.png")); series.saved(Paths.get("screenshots", "camera_x", "camera_x_002.png"));
        series.saved(Paths.get("screenshots", "camera_x", "camera_x_003.png"));
        series.failed(); series.canceled(); series.skipped(); series.skipped();
        series.end();
        assertEquals("連写 3枚を保存しました: フォルダー camera_x (001 〜 003)（実測 4.0枚/秒・見送り 2枚・失敗 1枚・中止 1枚）", series.summary());
        assertEquals("camera_x", series.directory().getFileName().toString());
        assertFalse(series.success());
        assertEquals("連写の保存中: 5枚（実測 4.0枚/秒）・保存待ち 1枚・見送り 2枚", series.progress(1));
    }

    // 連写の写真は、保存先の中の連写ごとのフォルダーへ、連番の名前で保存します。不正なフォルダー名は断ります。
    @Test public void seriesShotsAreSavedInTheirOwnFolder() throws Exception {
        java.nio.file.Path game = java.nio.file.Files.createTempDirectory("clientfeatures-series");
        CameraSettings settings = new CameraSettings();
        CameraGeometry geometry = new CameraGeometry(32, 18, settings, 16384);
        CameraStorage storage = new CameraStorage(); storage.folder = "trip";
        try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            raster.tile(0, 0, raster.width, raster.height, new int[raster.width * raster.height], raster.width);
            CameraSeries series = series();
            java.nio.file.Path file = CameraImages.save(raster, geometry, settings, game, storage, series.folder(), series.claim(0), null);
            assertEquals(game.resolve("screenshots").resolve("trip").resolve(series.folder()).toRealPath(), file.getParent().toRealPath());
            assertEquals(game.resolve("screenshots").resolve("trip").resolve("burst").toRealPath(), file.getParent().getParent().toRealPath());
            assertEquals(series.base + "_001.png", file.getFileName().toString());
            series.saved(file);
            assertTrue(series.summary(), series.summary().contains("フォルダー burst/" + series.base + " (001)"));
            for (String bad : new String[] {"../x", "a/b", ".hidden", "", "burst/", "burst/../x", "burst/a/b", "burst/.hidden"}) {
                try { CameraImages.save(raster, geometry, settings, game, storage, bad, "x", null); fail(bad); }
                catch (java.io.IOException expected) { }
            }
        }
    }

    // 連写の頻度は1-8枚/秒で、範囲外の保存値は範囲内に収めます。
    @Test public void burstRateIsBetweenOneAndEightPerSecond() {
        java.util.Properties values = new java.util.Properties(); values.setProperty("burstRate", "8");
        assertEquals(8, CameraSettings.read(values, "").burstRate, 0);
        values.setProperty("burstRate", "50");
        assertEquals(8, CameraSettings.read(values, "").burstRate, 0);
        values.setProperty("burstRate", "0.5");
        assertEquals(1, CameraSettings.read(values, "").burstRate, 0);
        assertEquals(125_000_000L, CameraBurst.interval(8));
        assertEquals(1_000_000_000L, CameraBurst.interval(0.2));
    }

    // 保存待ちがなければ大きさにかかわらず1枚は撮れ、あるときは枚数と合計の上限で見送ります。
    @Test public void queueAdmitsWithinLimits() {
        long huge = CameraClient.QUEUE_BYTES * 2;
        assertTrue(CameraClient.admits(0, 0, huge));
        assertFalse(CameraClient.admits(1, 0, huge));
        assertTrue(CameraClient.admits(1, 100, 100));
        assertFalse(CameraClient.admits(CameraClient.QUEUE_LIMIT, 0, 1));
        assertFalse(CameraClient.admits(2, CameraClient.QUEUE_BYTES - 10, 11));
        assertTrue(CameraClient.admits(2, CameraClient.QUEUE_BYTES - 10, 10));
    }
    // 速い連写は1回で描く110度までの広角に使い、方向ごとに描く110度超とシャッターブレは1枚ずつ撮る方式にします。
    @Test public void fastBurstCoversSingleViewWideLensButNotShutterBlur() {
        CameraSettings settings = new CameraSettings();
        assertTrue(CameraBurstView.lensAllows(settings, 70));
        assertTrue(CameraBurstView.lensAllows(settings, 90));
        assertTrue(CameraBurstView.lensAllows(settings, 110));
        assertFalse(CameraBurstView.lensAllows(settings, 110.1));
        settings.shutter = true;
        assertFalse(CameraBurstView.lensAllows(settings, 70));
    }
}
