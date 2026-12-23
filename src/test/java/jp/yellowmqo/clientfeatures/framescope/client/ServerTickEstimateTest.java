package jp.yellowmqo.clientfeatures.framescope.client;

import org.junit.Test;
import static org.junit.Assert.*;

public final class ServerTickEstimateTest {
    @Test public void estimatesServerTicksAndExpiresAnOldReading() {
        ServerTickEstimate estimate = new ServerTickEstimate();
        estimate.record(300, 1_000_000_000L);
        assertTrue(Double.isNaN(estimate.tps(1_500_000_000L)));
        estimate.record(320, 3_000_000_000L);
        assertEquals(10, estimate.tps(3_000_000_000L), 0.01);
        assertTrue(Double.isNaN(estimate.tps(19_000_000_000L)));
    }

    @Test public void packetsArrivingTogetherDoNotCreateAnInstantaneousSpike() {
        ServerTickEstimate estimate = new ServerTickEstimate();
        estimate.record(100, 1_000_000_000L);
        estimate.record(120, 1_010_000_000L);
        assertTrue(Double.isNaN(estimate.tps(1_020_000_000L)));
        estimate.record(140, 5_000_000_000L);
        assertEquals(10, estimate.tps(5_000_000_000L), 0.01);
        estimate.record(5, 6_000_000_000L);
        assertTrue(Double.isNaN(estimate.tps(6_000_000_000L)));
    }
}
