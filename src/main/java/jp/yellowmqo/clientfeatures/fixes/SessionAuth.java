package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.util.UUID;

/** 起動元ごとの保存形式を、接続処理から分離します。 */
abstract class SessionAuth {
    static final String LOGIN = "ランチャーでMinecraftアカウントにログインし直し、もう一度接続してください。";
    static final String RESTART = "このランチャーではセッションを自動で更新できません。ゲームを終了し、ランチャーから起動し直してください。";
    String name;
    abstract String cached(String rejected) throws IOException;
    abstract String refresh() throws IOException;

    static SessionAuth find(File game, UUID id, SessionHttp http) throws IOException {
        File modrinth = ModrinthCredentials.findDatabase(game);
        if (modrinth != null) return new ModrinthAuth(modrinth, id, http);
        LauncherAccount store = LauncherAccount.find(game, id);
        if (store != null) return new SavedLauncherAuth(store, http);
        // 純正ランチャーなどの自動で更新できない起動元では、起動し直すと新しい認証情報を受け取れます。
        throw new IOException(RESTART);
    }
}
