package jp.yellowmqo.clientfeatures.skin;

import java.util.concurrent.TimeUnit;

// 取得待ちと取得失敗を区別し、不完全な人物を自分のスキンとして表示しません。
final class SkinLoadState {
    private boolean waiting = true, cached;
    private long started;
    SkinLoadState(long now) { started = now; }
    void update(boolean ready, boolean cached, long now) {
        if (!ready && !waiting) started = now;
        waiting = !ready; this.cached = cached;
    }
    boolean spinning(long now) { return waiting && now - started < TimeUnit.SECONDS.toNanos(30); }
    String message(long now) {
        if (cached) return "保存済みスキンを表示中";
        if (!waiting) return "";
        return spinning(now) ? "スキンを読み込み中" : "スキンを取得できません";
    }
}
