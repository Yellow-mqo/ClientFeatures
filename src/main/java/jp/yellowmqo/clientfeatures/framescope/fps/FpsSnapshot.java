package jp.yellowmqo.clientfeatures.framescope.fps;

public final class FpsSnapshot {

    public static final FpsSnapshot EMPTY = new FpsSnapshot(0.0, 0.0, 0.0, 0.0, 0.0, false, false, false, false, false);
    public static final FpsSnapshot WARMING_UP = new FpsSnapshot(
        0.0,
        0.0,
        0.0,
        0.0,
        0.0,
        true,
        false,
        false,
        true,
        false);

    private final double instantaneousFps;
    private final double averageFps;
    private final double maximumFps;
    private final double onePercentLowFps;
    private final double pointOnePercentLowFps;
    private final boolean samplesAvailable;
    private final boolean onePercentLowAvailable;
    private final boolean pointOnePercentLowAvailable;
    private final boolean warmingUp;
    private final boolean statisticsAvailable;

    public FpsSnapshot(double instantaneousFps, double averageFps, double maximumFps, double onePercentLowFps,
        double pointOnePercentLowFps, boolean samplesAvailable, boolean onePercentLowAvailable,
        boolean pointOnePercentLowAvailable) {
        this.instantaneousFps = instantaneousFps;
        this.averageFps = averageFps;
        this.maximumFps = maximumFps;
        this.onePercentLowFps = onePercentLowFps;
        this.pointOnePercentLowFps = pointOnePercentLowFps;
        this.samplesAvailable = samplesAvailable;
        this.onePercentLowAvailable = onePercentLowAvailable;
        this.pointOnePercentLowAvailable = pointOnePercentLowAvailable;
        warmingUp = false;
        statisticsAvailable = true;
    }

    private FpsSnapshot(double instantaneousFps, double averageFps, double maximumFps, double onePercentLowFps,
        double pointOnePercentLowFps, boolean samplesAvailable, boolean onePercentLowAvailable,
        boolean pointOnePercentLowAvailable, boolean warmingUp, boolean statisticsAvailable) {
        this.instantaneousFps = instantaneousFps;
        this.averageFps = averageFps;
        this.maximumFps = maximumFps;
        this.onePercentLowFps = onePercentLowFps;
        this.pointOnePercentLowFps = pointOnePercentLowFps;
        this.samplesAvailable = samplesAvailable;
        this.onePercentLowAvailable = onePercentLowAvailable;
        this.pointOnePercentLowAvailable = pointOnePercentLowAvailable;
        this.warmingUp = warmingUp;
        this.statisticsAvailable = statisticsAvailable;
    }

    public double getInstantaneousFps() {
        return instantaneousFps;
    }

    public double getAverageFps() {
        return averageFps;
    }

    public double getMaximumFps() {
        return maximumFps;
    }

    public double getOnePercentLowFps() {
        return onePercentLowFps;
    }

    public double getPointOnePercentLowFps() {
        return pointOnePercentLowFps;
    }

    public boolean hasSamples() {
        return samplesAvailable;
    }

    public boolean hasOnePercentLow() {
        return onePercentLowAvailable;
    }

    public boolean hasPointOnePercentLow() {
        return pointOnePercentLowAvailable;
    }

    public boolean isWarmingUp() {
        return warmingUp;
    }

    public boolean hasStatistics() {
        return statisticsAvailable;
    }

    public static FpsSnapshot currentOnly(double instantaneousFps) {
        return new FpsSnapshot(instantaneousFps, 0.0, 0.0, 0.0, 0.0, true, false, false, false, false);
    }

    public FpsSnapshot withInstantaneousFps(double value) {
        return new FpsSnapshot(
            value,
            averageFps,
            maximumFps,
            onePercentLowFps,
            pointOnePercentLowFps,
            samplesAvailable,
            onePercentLowAvailable,
            pointOnePercentLowAvailable,
            warmingUp,
            statisticsAvailable);
    }
}

