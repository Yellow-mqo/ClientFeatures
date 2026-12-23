package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;

/** 接続ごとに認証更新を1回、一時的な通信の再試行を最大2回に制限します。 */
final class LoginRecovery {
    interface Actions {
        void check() throws IOException;
        void join(String token) throws IOException;
        String cached(String rejected) throws IOException;
        String refresh() throws IOException;
        void pause(long milliseconds, String status) throws IOException;
        void status(String status);
    }
    static String run(String initial, boolean recovery, boolean retry, Actions actions) throws IOException {
        String token = initial;
        boolean cacheChecked = false, refreshed = false;
        int retries = 0;
        while (true) {
            actions.check();
            try { actions.join(token); actions.check(); return token; }
            catch (SessionHttp.Failure failure) {
                if (failure.invalid && recovery && !refreshed) {
                    actions.status("ランチャーの認証情報を確認しています...");
                    if (!cacheChecked) {
                        cacheChecked = true;
                        String cached = actions.cached(token);
                        if (cached != null) { token = cached; continue; }
                    }
                    actions.check(); actions.status("セッションを更新しています...");
                    refreshed = true; token = actions.refresh(); continue;
                }
                if (failure.invalid) throw new IOException(recovery ? SessionAuth.LOGIN : "セッションが無効です。ランチャーからMinecraftを起動し直してください。");
                if (!retry || !failure.retryable() || retries >= 2) throw failure;
                long wait = Math.max(1000L << retries, failure.retryAfter);
                retries++;
                actions.pause(wait, "認証通信を再試行しています (" + retries + "/2)...");
            }
        }
    }
}
