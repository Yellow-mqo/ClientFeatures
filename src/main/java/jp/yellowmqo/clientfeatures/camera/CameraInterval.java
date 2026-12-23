package jp.yellowmqo.clientfeatures.camera;

// インターバル撮影の予定です。撮影操作で開始し、すぐに1枚目を撮ってから、設定の間隔で撮り続けます。
// 次の予定は連写と同じく前回の予定から数え、遅れた分をまとめて撮ることはしません。
final class CameraInterval {
    private boolean running;
    private long next, started;
    boolean running() { return running; }
    void start(long now) { running = true; next = now; started = now; }
    long elapsed(long now) { return now - started; }
    void stop() { running = false; }
    boolean ready(long now, boolean busy) { return running && !busy && now - next >= 0; }
    void captured(long now, int seconds) { next = CameraBurst.schedule(next, now, interval(seconds)); }
    /** 次の撮影までの残り秒数(切り上げ)です。 */
    int remaining(long now) { return running ? (int) Math.max(0, (next - now + 999_999_999L) / 1_000_000_000L) : 0; }
    /**
     * 停止タイマーの残りです。時間の単位は開始からの経過時間、「枚」は撮った枚数で数えます。
     * 時間は1回分の撮影の途中でも止め、枚数は最後の1枚を撮った時点で止めます。タイマーなしなら-1を返します。
     */
    static long remaining(long elapsed, int taken, int stop, int unit) {
        if (stop <= 0) return -1;
        if (unit == 3) return Math.max(0, stop - taken);
        long limit = stop * (unit == 0 ? 1L : unit == 1 ? 60L : 3600L) * 1_000_000_000L;
        return Math.max(0, limit - elapsed);
    }
    /** 停止タイマーの残りの表示です。タイマーなしならnullです。 */
    static String remainingLabel(long elapsed, int taken, int stop, int unit) {
        long left = remaining(elapsed, taken, stop, unit);
        if (left < 0) return null;
        if (unit == 3) return "残り " + left + "枚";
        long seconds = (left + 999_999_999L) / 1_000_000_000L;
        return "残り " + (seconds >= 3600 ? seconds / 3600 + "時間" + seconds % 3600 / 60 + "分"
            : seconds >= 60 ? seconds / 60 + "分" + seconds % 60 + "秒" : seconds + "秒");
    }
    /** 停止タイマーの設定の表示です(例: 「10分後に停止」)。タイマーなしならnullです。 */
    static String stopLabel(int stop, int unit) {
        return stop <= 0 ? null : stop + CameraSettings.INTERVAL_STOP_UNITS[unit] + (unit == 3 ? "で停止" : "後に停止");
    }
    static long interval(int seconds) {
        return Math.max(CameraSettings.INTERVAL_MIN, Math.min(CameraSettings.INTERVAL_MAX, seconds)) * 1_000_000_000L;
    }
}
