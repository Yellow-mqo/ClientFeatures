package jp.yellowmqo.clientfeatures.title;

public final class PanoramaMotion {
    private long previous = Long.MIN_VALUE;
    private double ticks;
    public double advance(long now, double speed) {
        if (previous != Long.MIN_VALUE) {
            // 設定画面から戻った際の大きな時間差で視点を飛ばさないようにします。
            long elapsed = Math.max(0, Math.min(250000000L, now - previous));
            ticks += elapsed / 50000000.0 * TitleSettings.normalizeSpeed(speed);
        }
        previous = now; return ticks;
    }
}
