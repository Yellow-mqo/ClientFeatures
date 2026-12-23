package jp.yellowmqo.clientfeatures.framescope.fps;

import java.util.Arrays;

public final class FpsStatistics {

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final int MINIMUM_ONE_PERCENT_SAMPLES = 100;
    private static final int MINIMUM_POINT_ONE_PERCENT_SAMPLES = 1000;

    public FpsSnapshot calculate(long[] frameTimes) {
        if (frameTimes.length == 0) {
            return FpsSnapshot.EMPTY;
        }

        long totalNanos = 0L;
        long minimumFrameTime = Long.MAX_VALUE;
        for (long frameTime : frameTimes) {
            totalNanos += frameTime;
            minimumFrameTime = Math.min(minimumFrameTime, frameTime);
        }

        double instantaneousFps = toFps(frameTimes[frameTimes.length - 1]);
        double averageFps = frameTimes.length * NANOS_PER_SECOND / totalNanos;
        double maximumFps = toFps(minimumFrameTime);

        Arrays.sort(frameTimes);
        boolean onePercentAvailable = frameTimes.length >= MINIMUM_ONE_PERCENT_SAMPLES;
        boolean pointOnePercentAvailable = frameTimes.length >= MINIMUM_POINT_ONE_PERCENT_SAMPLES;
        double onePercentLow = onePercentAvailable ? calculateLow(frameTimes, 0.01) : 0.0;
        double pointOnePercentLow = pointOnePercentAvailable ? calculateLow(frameTimes, 0.001) : 0.0;

        return new FpsSnapshot(
            instantaneousFps,
            averageFps,
            maximumFps,
            onePercentLow,
            pointOnePercentLow,
            true,
            onePercentAvailable,
            pointOnePercentAvailable);
    }

    private static double calculateLow(long[] sortedFrameTimes, double proportion) {
        int sampleCount = Math.max(1, (int) Math.ceil(sortedFrameTimes.length * proportion));
        int firstIndex = sortedFrameTimes.length - sampleCount;
        long slowFrameTotalNanos = 0L;
        for (int index = firstIndex; index < sortedFrameTimes.length; index++) {
            slowFrameTotalNanos += sortedFrameTimes[index];
        }
        return sampleCount * NANOS_PER_SECOND / slowFrameTotalNanos;
    }

    private static double toFps(long frameTimeNanos) {
        return NANOS_PER_SECOND / frameTimeNanos;
    }
}

