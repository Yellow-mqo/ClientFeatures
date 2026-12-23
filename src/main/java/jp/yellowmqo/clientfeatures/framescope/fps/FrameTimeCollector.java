package jp.yellowmqo.clientfeatures.framescope.fps;

public final class FrameTimeCollector {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final int EXPECTED_MAX_FPS = 4096;

    private final long windowNanos;
    private final long[] frameTimes;

    private int head;
    private int size;
    private long totalNanos;
    private long previousFrameNanos;
    private boolean previousFrameAvailable;

    public FrameTimeCollector(int windowSeconds) {
        windowNanos = windowSeconds * NANOS_PER_SECOND;
        frameTimes = new long[Math.max(1024, windowSeconds * EXPECTED_MAX_FPS)];
    }

    public void recordFrame(long nowNanos, boolean active) {
        if (!active) {
            reset();
            return;
        }

        if (!previousFrameAvailable) {
            previousFrameNanos = nowNanos;
            previousFrameAvailable = true;
            return;
        }

        long frameTime = nowNanos - previousFrameNanos;
        previousFrameNanos = nowNanos;
        if (frameTime <= 0L) {
            return;
        }

        add(frameTime);
        trimToWindow();
    }

    public void reset() {
        head = 0;
        size = 0;
        totalNanos = 0L;
        previousFrameNanos = 0L;
        previousFrameAvailable = false;
    }

    public long[] copyFrameTimes() {
        long[] copy = new long[size];
        for (int index = 0; index < size; index++) {
            copy[index] = frameTimes[(head + index) % frameTimes.length];
        }
        return copy;
    }

    public boolean hasSamples() {
        return size > 0;
    }

    public long getLatestFrameTime() {
        if (size == 0) {
            return 0L;
        }
        int latestIndex = (head + size - 1) % frameTimes.length;
        return frameTimes[latestIndex];
    }

    private void add(long frameTime) {
        if (size == frameTimes.length) {
            removeOldest();
        }

        int tail = (head + size) % frameTimes.length;
        frameTimes[tail] = frameTime;
        size++;
        totalNanos += frameTime;
    }

    private void trimToWindow() {
        // 最新のサンプルだけで期間を超える場合も、その1件は残す。
        while (size > 1 && totalNanos - frameTimes[head] >= windowNanos) {
            removeOldest();
        }
    }

    private void removeOldest() {
        totalNanos -= frameTimes[head];
        head = (head + 1) % frameTimes.length;
        size--;
    }
}

