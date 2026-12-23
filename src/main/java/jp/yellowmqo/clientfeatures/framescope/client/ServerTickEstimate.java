package jp.yellowmqo.clientfeatures.framescope.client;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.minecraft.network.play.server.S03PacketTimeUpdate;

final class ServerTickEstimate extends ChannelInboundHandlerAdapter {
    private static final long TIMEOUT = 15_000_000_000L;
    private long previousTick, previousTime;
    private double average;
    private volatile Sample latest;

    @Override public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        if (message instanceof S03PacketTimeUpdate) {
            record(((S03PacketTimeUpdate) message).func_149366_c(), System.nanoTime());
        }
        super.channelRead(context, message);
    }

    // 昼夜サイクルの時刻ではなく、時刻同期パケットに含まれる総経過tickを使います。
    void record(long tick, long now) {
        long elapsed = now - previousTime;
        long ticks = tick - previousTick;
        if (previousTime != 0 && elapsed >= 100_000_000L && elapsed <= TIMEOUT && ticks > 0) {
            double rate = Math.min(20, ticks * 1_000_000_000D / elapsed);
            average = latest == null ? rate : average * 0.75 + rate * 0.25;
            latest = new Sample(now, average);
        } else if (elapsed > TIMEOUT || ticks < 0) {
            latest = null;
        } else if (previousTime != 0) {
            // まとめて届いたパケットは次回の間隔の集計に含めます。
            return;
        }
        previousTick = tick;
        previousTime = now;
    }

    double tps(long now) {
        Sample sample = latest;
        return sample != null && now - sample.time <= TIMEOUT ? sample.tps : Double.NaN;
    }

    private static final class Sample {
        final long time;
        final double tps;
        Sample(long time, double tps) { this.time = time; this.tps = tps; }
    }
}
