package jp.yellowmqo.clientfeatures.camera;

import java.util.function.IntPredicate;

// 保存が遅れても撮影要求をためず、完了後に次の1枚だけを予約します。
final class CameraBurst {
    private boolean running;
    private long next;
    private int trigger;
    boolean running() { return running; }
    void start(long now, double rate, int trigger) { this.trigger = trigger; running = true; captured(now, rate); }
    boolean held(IntPredicate keyboard, IntPredicate mouse) {
        return running && (trigger >= 0 ? keyboard.test(trigger) : mouse.test(trigger + 100));
    }
    void stop() { running = false; }
    /**
     * 撮った(または見送った)後に次の予定を決めます。予定より後のフレームで撮るため、次の予定を前回の予定から数え、
     * フレームの間隔による遅れが積み重ならないようにします。予定より前に撮った場合(押した直後の1枚)と、
     * 1回分以上遅れた場合は、撮った時刻から数え直し、遅れた分をまとめて撮ることはしません。
     */
    void captured(long now, double rate) { next = schedule(next, now, interval(rate)); }
    /** 次の予定です。連写とインターバル撮影で共通に使います。 */
    static long schedule(long next, long now, long interval) {
        long planned = next + interval;
        return now - next < 0 || planned - now <= 0 ? now + interval : planned;
    }
    boolean ready(long now, boolean busy) { return running && !busy && now - next >= 0; }
    static long interval(double rate) { return (long) (1_000_000_000L / CameraSettings.clamp(rate, CameraSettings.BURST_RATE_MIN, CameraSettings.BURST_RATE_MAX)); }
}
