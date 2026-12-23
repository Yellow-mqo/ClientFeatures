package jp.yellowmqo.clientfeatures.camera;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;

// 撮影と保存の各段階にかかった時間を集計し、1枚ごとにログへ出します。保存が遅いときの切り分けに使います。
final class CameraTimings {
    private final String title;
    private final long start = System.nanoTime();
    private final Map<String, long[]> phases = new LinkedHashMap<>();
    private final StringBuilder notes = new StringBuilder();

    CameraTimings(String title) { this.title = title; }

    /** nullでも呼べるよう、計測しないときは何もしません。 */
    static long now(CameraTimings timings) { return timings == null ? 0L : System.nanoTime(); }

    static void add(CameraTimings timings, String phase, long since) {
        if (timings != null) timings.add(phase, System.nanoTime() - since);
    }

    synchronized void add(String phase, long nanos) {
        long[] value = phases.get(phase);
        if (value == null) phases.put(phase, value = new long[2]);
        value[0] += nanos;
        value[1]++;
    }

    synchronized void note(String text) { notes.append(notes.length() == 0 ? "" : ", ").append(text); }

    synchronized String summary() {
        StringBuilder text = new StringBuilder(title).append(": 合計 ").append(millis(System.nanoTime() - start)).append(" ms");
        for (Map.Entry<String, long[]> phase : phases.entrySet()) {
            text.append(" / ").append(phase.getKey()).append(' ').append(millis(phase.getValue()[0])).append(" ms");
            if (phase.getValue()[1] > 1) text.append(" (").append(phase.getValue()[1]).append("回)");
        }
        if (notes.length() > 0) text.append(" [").append(notes).append(']');
        return text.toString();
    }

    void log() { LogManager.getLogger("ClientFeatures/Camera").info(summary()); }

    private static long millis(long nanos) { return Math.round(nanos / 1_000_000.0); }
}
