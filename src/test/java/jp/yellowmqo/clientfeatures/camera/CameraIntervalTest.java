package jp.yellowmqo.clientfeatures.camera;

import java.nio.file.Paths;
import java.util.Date;
import java.util.Properties;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraIntervalTest {
    // 開始するとすぐに1枚目を撮り、その後は設定の間隔で撮ります。遅れた分をまとめて撮ることはしません。
    @Test public void firstShotIsImmediateAndLaterShotsKeepTheInterval() {
        CameraInterval interval = new CameraInterval(); long start = 1_000_000_000L, frame = 16_000_000L;
        assertFalse(interval.ready(start, false));
        interval.start(start);
        assertTrue(interval.ready(start, false));
        assertFalse("撮影中・露光中は待つ", interval.ready(start, true));
        interval.captured(start + frame, 5);
        assertFalse(interval.ready(start + 4_000_000_000L, false));
        assertEquals(4, interval.remaining(start + 1_500_000_000L));
        int shots = 1;
        for (long now = start + 2 * frame; now < start + 60_000_000_000L + frame; now += frame)
            if (interval.ready(now, false)) { interval.captured(now, 5); shots++; }
        assertEquals(13, shots);
        // 保存の都合などで大きく遅れても、まとめて撮らずに撮った時刻から数え直します。
        long late = start + 200_000_000_000L;
        assertTrue(interval.ready(late, false)); interval.captured(late, 5);
        assertFalse(interval.ready(late + 4_999_999_999L, false)); assertTrue(interval.ready(late + 5_000_000_000L, false));
        interval.stop();
        assertFalse(interval.ready(Long.MAX_VALUE, false)); assertEquals(0, interval.remaining(late));
    }

    @Test public void intervalSettingsAreSavedClampedAndExclusiveWithBurst() {
        CameraSettings settings = new CameraSettings();
        assertFalse(settings.interval); assertEquals(5, settings.intervalSeconds);
        settings.interval = true; settings.intervalSeconds = 90;
        CameraSettings copy = settings.copy();
        assertTrue(copy.interval); assertEquals(90, copy.intervalSeconds);
        Properties values = new Properties();
        values.setProperty("burst", "true"); values.setProperty("interval", "true"); values.setProperty("intervalSeconds", "5000");
        CameraSettings loaded = CameraSettings.read(values, "");
        assertTrue(loaded.interval); assertFalse("連写とは同時に使えない", loaded.burst);
        assertEquals(CameraSettings.INTERVAL_MAX, loaded.intervalSeconds);
        values.setProperty("intervalSeconds", "0");
        assertEquals(CameraSettings.INTERVAL_MIN, CameraSettings.read(values, "").intervalSeconds);
        loaded.intervalSeconds = 0;
        try { loaded.validate(); fail(); } catch (IllegalArgumentException expected) { }
    }

    // 停止タイマーは、時間なら開始からの経過時間、枚数なら撮った枚数で数えます。
    @Test public void stopTimerCountsElapsedTimeOrShots() {
        long second = 1_000_000_000L;
        assertEquals(-1, CameraInterval.remaining(0, 0, 0, 1));
        assertNull(CameraInterval.remainingLabel(0, 0, 0, 1)); assertNull(CameraInterval.stopLabel(0, 1));
        assertEquals(10 * second, CameraInterval.remaining(0, 0, 10, 0));
        assertEquals(0, CameraInterval.remaining(10 * second, 0, 10, 0));
        assertEquals(0, CameraInterval.remaining(11 * second, 0, 10, 0));
        assertEquals(600 * second - 1, CameraInterval.remaining(1, 0, 10, 1));
        assertEquals(2 * 3600 * second, CameraInterval.remaining(0, 0, 2, 2));
        assertEquals(3, CameraInterval.remaining(Long.MAX_VALUE / 2, 2, 5, 3));
        assertEquals(0, CameraInterval.remaining(0, 6, 5, 3));
        assertEquals("残り 9分12秒", CameraInterval.remainingLabel(48 * second, 0, 10, 1));
        assertEquals("残り 1時間58分", CameraInterval.remainingLabel(61 * second, 0, 2, 2));
        assertEquals("残り 3秒", CameraInterval.remainingLabel(7 * second, 0, 10, 0));
        assertEquals("残り 3枚", CameraInterval.remainingLabel(0, 2, 5, 3));
        assertEquals("10分後に停止", CameraInterval.stopLabel(10, 1));
        assertEquals("100枚で停止", CameraInterval.stopLabel(100, 3));
        assertEquals(0, CameraControls.parseStop("")); assertEquals(9999, CameraControls.parseStop("99999")); assertEquals(30, CameraControls.parseStop("030"));
        Properties values = new Properties(); values.setProperty("intervalStop", "-3"); values.setProperty("intervalStopUnit", "9");
        CameraSettings loaded = CameraSettings.read(values, "");
        assertEquals(0, loaded.intervalStop); assertEquals(3, loaded.intervalStopUnit);
        // 切り替えが無効なら、値があってもタイマーなしです。
        CameraSettings timer = new CameraSettings();
        assertFalse(timer.intervalTimer); assertEquals(10, timer.intervalStop); assertEquals(0, timer.intervalStopValue());
        timer.intervalTimer = true; assertEquals(10, timer.intervalStopValue());
        // 有効で値が1未満(空欄・0)なら入力の誤りで、インターバル撮影を開始しません。無効なら値を問いません。
        assertFalse(timer.intervalStopInvalid());
        timer.intervalStop = CameraControls.parseStop("0"); assertTrue(timer.intervalStopInvalid());
        timer.intervalStop = CameraControls.parseStop(""); assertTrue(timer.intervalStopInvalid());
        timer.intervalTimer = false; assertFalse(timer.intervalStopInvalid());
        timer.intervalTimer = true; timer.intervalStop = 1; assertFalse(timer.intervalStopInvalid());
        timer.intervalStop = 10;
        assertTrue(timer.copy().intervalTimer);
        loaded.intervalStopUnit = 4;
        try { loaded.validate(); fail(); } catch (IllegalArgumentException expected) { }
    }

    @Test public void intervalLabelUsesMinutesFromSixtySeconds() {
        assertEquals("5秒", CameraSettings.intervalLabel(5));
        assertEquals("1分", CameraSettings.intervalLabel(60));
        assertEquals("1分30秒", CameraSettings.intervalLabel(90));
        assertEquals("10分", CameraSettings.intervalLabel(600));
    }

    // インターバル撮影の結果は、連写と同じくフォルダーと連番でまとめ、実際の枚数/秒は示しません。
    @Test public void intervalSeriesReportsWithoutRate() {
        CameraSeries series = new CameraSeries("インターバル撮影", false, "camera", new Date(0));
        series.claim(0); series.claim(5_000_000_000L);
        assertEquals("インターバル撮影中: 2枚・次まで 3秒・保存待ち 1枚", series.progress(1, 3));
        series.saved(Paths.get("screenshots", "camera_x", "camera_x_001.png")); series.saved(Paths.get("screenshots", "camera_x", "camera_x_002.png"));
        series.skipped(); series.end();
        assertTrue(series.report());
        assertEquals("インターバル撮影 2枚を保存しました: フォルダー camera_x (001 〜 002)（見送り 1枚）", series.summary());
        assertEquals("インターバル撮影で保存した写真はありません", new CameraSeries("インターバル撮影", false, "camera", new Date(0)).summary());
    }
}
