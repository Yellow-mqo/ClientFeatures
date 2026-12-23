package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.util.UUID;

/** 起動元のModrinth Appから、現在のプレイヤーと一致するアカウントだけを読みます。 */
final class ModrinthCredentials {
    static final String LOGIN = "Modrinth AppでMinecraftアカウントにログインし直し、もう一度接続してください。";
    final File database;
    final UUID id;
    final String name, access, refresh;
    private ModrinthCredentials(File database, UUID id, String[] row) {
        this.database = database; this.id = id; name = row[0]; access = row[1]; refresh = row[2];
    }
    static File findDatabase(File game) throws IOException {
        // ほかのランチャーの認証情報や、無関係なアカウントの保存先は探索しません。
        for (File current = game.getCanonicalFile(); current != null; current = current.getParentFile()) {
            File parent = current.getParentFile();
            if (parent != null && parent.getName().equals("profiles") && parent.getParentFile() != null) {
                File database = new File(parent.getParentFile(), "app.db");
                if (database.isFile()) return database;
            }
        }
        return null;
    }
    static ModrinthCredentials read(File database, UUID id) throws IOException {
        String[][] rows = LauncherDatabase.query(database, false,
            "SELECT username,access_token,refresh_token FROM minecraft_users WHERE lower(replace(uuid,'-',''))=?",
            id.toString().replace("-", ""));
        if (rows.length != 1 || rows[0].length != 3) throw new IOException(LOGIN);
        return new ModrinthCredentials(database, id, rows[0]);
    }
    void rotate(String next) throws IOException {
        changed("UPDATE minecraft_users SET refresh_token=? WHERE lower(replace(uuid,'-',''))=? AND refresh_token=? AND access_token=?",
            next, compact(), refresh, access);
    }
    void save(String nextRefresh, String nextAccess, long expires) throws IOException {
        changed("UPDATE minecraft_users SET access_token=?,expires=? WHERE lower(replace(uuid,'-',''))=? AND refresh_token=? AND access_token=?",
            nextAccess, Long.toString(expires), compact(), nextRefresh, access);
    }
    private String compact() { return id.toString().replace("-", ""); }
    private void changed(String sql, String... parameters) throws IOException {
        String[][] rows = LauncherDatabase.query(database, true, sql, parameters);
        if (rows.length != 1 || !rows[0][0].equals("1"))
            throw new IOException("Modrinth App側の認証情報が変わりました。もう一度接続してください。");
    }
}
