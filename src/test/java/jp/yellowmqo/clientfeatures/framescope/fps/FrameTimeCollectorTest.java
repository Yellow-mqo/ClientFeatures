package jp.yellowmqo.clientfeatures.framescope.fps;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FrameTimeCollectorTest {

    @Test
    public void 設定期間を覆う最新サンプルだけを保持する() {
        FrameTimeCollector collector = new FrameTimeCollector(5);
        long now = 1L;
        collector.recordFrame(now, true);

        for (int index = 0; index < 4; index++) {
            now += 2_000_000_000L;
            collector.recordFrame(now, true);
        }

        assertArrayEquals(new long[] { 2_000_000_000L, 2_000_000_000L, 2_000_000_000L }, collector.copyFrameTimes());
    }

    @Test
    public void 非アクティブになるとサンプルを破棄する() {
        FrameTimeCollector collector = new FrameTimeCollector(5);
        collector.recordFrame(1L, true);
        collector.recordFrame(10_000_001L, true);
        collector.recordFrame(20_000_001L, false);

        assertArrayEquals(new long[0], collector.copyFrameTimes());
        assertFalse(collector.hasSamples());
    }

    @Test
    public void 最新のフレーム時間を軽量に取得する() {
        FrameTimeCollector collector = new FrameTimeCollector(5);
        collector.recordFrame(1L, true);
        collector.recordFrame(10_000_001L, true);
        collector.recordFrame(30_000_001L, true);

        assertTrue(collector.hasSamples());
        assertEquals(20_000_000L, collector.getLatestFrameTime());
    }
}

