package jp.yellowmqo.clientfeatures.framescope.fps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FpsStatisticsTest {

    private final FpsStatistics statistics = new FpsStatistics();

    @Test
    public void 空のサンプルでは空の結果を返す() {
        assertSame(FpsSnapshot.EMPTY, statistics.calculate(new long[0]));
    }

    @Test
    public void 一定のフレーム時間から各FPSを計算する() {
        long[] frameTimes = new long[1000];
        for (int index = 0; index < frameTimes.length; index++) {
            frameTimes[index] = 10_000_000L;
        }

        FpsSnapshot snapshot = statistics.calculate(frameTimes);

        assertEquals(100.0, snapshot.getInstantaneousFps(), 0.0001);
        assertEquals(100.0, snapshot.getAverageFps(), 0.0001);
        assertEquals(100.0, snapshot.getMaximumFps(), 0.0001);
        assertEquals(100.0, snapshot.getOnePercentLowFps(), 0.0001);
        assertEquals(100.0, snapshot.getPointOnePercentLowFps(), 0.0001);
    }

    @Test
    public void 遅い側のフレーム時間からLowを計算する() {
        long[] frameTimes = new long[1000];
        for (int index = 0; index < frameTimes.length; index++) {
            frameTimes[index] = index < 990 ? 10_000_000L : 20_000_000L;
        }

        FpsSnapshot snapshot = statistics.calculate(frameTimes);

        assertEquals(50.0, snapshot.getInstantaneousFps(), 0.0001);
        assertEquals(1000.0 / 10.1, snapshot.getAverageFps(), 0.0001);
        assertEquals(100.0, snapshot.getMaximumFps(), 0.0001);
        assertEquals(50.0, snapshot.getOnePercentLowFps(), 0.0001);
        assertEquals(50.0, snapshot.getPointOnePercentLowFps(), 0.0001);
    }

    @Test
    public void サンプル不足のLowを利用不可にする() {
        long[] frameTimes = new long[99];
        for (int index = 0; index < frameTimes.length; index++) {
            frameTimes[index] = 10_000_000L;
        }

        FpsSnapshot snapshot = statistics.calculate(frameTimes);

        assertTrue(snapshot.hasSamples());
        assertFalse(snapshot.hasOnePercentLow());
        assertFalse(snapshot.hasPointOnePercentLow());
    }

    @Test
    public void 瞬間FPSだけを更新して他の統計値を維持する() {
        FpsSnapshot original = new FpsSnapshot(60.0, 58.0, 120.0, 45.0, 30.0, true, true, true);

        FpsSnapshot updated = original.withInstantaneousFps(90.0);

        assertEquals(90.0, updated.getInstantaneousFps(), 0.0001);
        assertEquals(58.0, updated.getAverageFps(), 0.0001);
        assertEquals(120.0, updated.getMaximumFps(), 0.0001);
        assertEquals(45.0, updated.getOnePercentLowFps(), 0.0001);
        assertEquals(30.0, updated.getPointOnePercentLowFps(), 0.0001);
        assertTrue(updated.hasStatistics());
    }

    @Test
    public void ウォームアップ中は表示枠だけを有効にする() {
        FpsSnapshot snapshot = FpsSnapshot.WARMING_UP;
        FpsSnapshot withCurrentFps = snapshot.withInstantaneousFps(144.0);

        assertTrue(snapshot.hasSamples());
        assertTrue(snapshot.isWarmingUp());
        assertFalse(snapshot.hasStatistics());
        assertFalse(snapshot.hasOnePercentLow());
        assertFalse(snapshot.hasPointOnePercentLow());
        assertTrue(withCurrentFps.isWarmingUp());
        assertEquals(144.0, withCurrentFps.getInstantaneousFps(), 0.0001);
    }

    @Test
    public void currentOnlySnapshotKeepsOnlyInstantaneousFpsAvailable() {
        FpsSnapshot snapshot = FpsSnapshot.currentOnly(30.0);
        FpsSnapshot updated = snapshot.withInstantaneousFps(20.0);

        assertTrue(snapshot.hasSamples());
        assertFalse(snapshot.isWarmingUp());
        assertFalse(snapshot.hasStatistics());
        assertFalse(snapshot.hasOnePercentLow());
        assertFalse(snapshot.hasPointOnePercentLow());
        assertEquals(20.0, updated.getInstantaneousFps(), 0.0001);
        assertFalse(updated.hasStatistics());
    }
}

