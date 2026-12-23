package jp.yellowmqo.clientfeatures.camera;

// 前後のフレームを時間で重み付けし、合計を露光時間で正規化します。
final class CameraShutterTiming {
    private final double duration;
    private long start, previous;
    private boolean started, finished;
    CameraShutterTiming(double seconds) { duration = seconds; }
    double[] sample(long now) {
        if (!started) { started = true; start = previous = now; return new double[] {0, 0}; }
        if (finished) return new double[] {0, 0};
        double elapsed = Math.max(0, (now - start) / 1_000_000_000.0);
        double before = Math.max(0, (previous - start) / 1_000_000_000.0);
        double interval = Math.max(0, Math.min(elapsed, duration) - before);
        double fraction = elapsed > before ? interval / (elapsed - before) : 0;
        previous = now; finished = elapsed >= duration;
        // 終端を越えたフレームは露光時間内の割合だけを使い、速いシャッターのブレを抑えます。
        return new double[] {interval * (1 - fraction / 2), interval * fraction / 2};
    }
    boolean finished() { return finished; }
}
