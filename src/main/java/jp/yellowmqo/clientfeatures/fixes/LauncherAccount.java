package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Prism・MultiMC・GDLauncher Carbonの保存情報を読み取り専用で扱います。 */
final class LauncherAccount {
    enum Kind {
        PRISM("Prism Launcher", "c36a9fb6-4f2a-41ff-90bd-ae7cc92031eb"),
        MULTIMC("MultiMC", "499546d9-bbfe-4b9b-a086-eb3d75afb78f"),
        GD("GDLauncher Carbon", "");
        final String title, client;
        Kind(String title, String client) { this.title = title; this.client = client; }
    }
    static final class Snapshot {
        final String access, refresh, client;
        Snapshot(String access, String refresh, String client) { this.access = access; this.refresh = refresh; this.client = client; }
        boolean same(Snapshot other) { return access.equals(other.access) && refresh.equals(other.refresh) && client.equals(other.client); }
    }
    final File file;
    final UUID id;
    final Kind kind;
    LauncherAccount(File file, UUID id, Kind kind) throws IOException { this.file = file.getCanonicalFile(); this.id = id; this.kind = kind; }
    String login() { return kind.title + "でMinecraftアカウントにログインし直し、もう一度接続してください。"; }
    String key() { return kind.name() + ":" + file.getPath() + ":" + id; }

    static LauncherAccount find(File game, UUID id) throws IOException {
        // ゲームの祖先だけを調べ、別のランチャーやユーザーの保存先は探索しません。
        boolean instance = false;
        for (File current = game.getCanonicalFile(); current != null; current = current.getParentFile()) {
            if (new File(current, "instance.cfg").isFile()) instance = true;
            File accounts = new File(current, "accounts.json");
            if (instance && accounts.isFile()) {
                if (new File(current, "prismlauncher.cfg").isFile()) return new LauncherAccount(accounts, id, Kind.PRISM);
                if (new File(current, "multimc.cfg").isFile()) return new LauncherAccount(accounts, id, Kind.MULTIMC);
            }
            File parent = current.getParentFile();
            if (parent != null && parent.getName().equals("instances") && parent.getParentFile() != null
                && new File(current, "instance.json").isFile()) {
                File database = new File(parent.getParentFile(), "gdl_conf.db");
                if (database.isFile()) return new LauncherAccount(database, id, Kind.GD);
            }
        }
        return null;
    }

    Snapshot read() throws IOException {
        try {
            if (kind == Kind.GD) {
                String[][] rows = LauncherDatabase.query(file, false,
                    "SELECT accessToken,msRefreshToken,idToken FROM Account WHERE lower(replace(uuid,'-',''))=?", compact(id.toString()));
                if (rows.length != 1 || rows[0].length != 3) throw new IOException(login());
                return new Snapshot(value(rows[0][0]), value(rows[0][1]), audience(value(rows[0][2])));
            }
            JsonObject root = new JsonParser().parse(readText(file)).getAsJsonObject();
            if (root.get("formatVersion").getAsInt() != 3) throw new IOException(login());
            Snapshot found = null;
            for (JsonElement element : root.getAsJsonArray("accounts")) {
                JsonObject account = element.getAsJsonObject();
                if (!"MSA".equals(optional(account, "type"))) continue;
                JsonObject profile = account.getAsJsonObject("profile");
                if (profile == null || !compact(id.toString()).equalsIgnoreCase(compact(optional(profile, "id")))) continue;
                if (found != null) throw new IOException(login());
                String client = kind.client;
                if (kind == Kind.PRISM) {
                    String stored = optional(account, "msa-client-id");
                    String override = prismOverride();
                    client = !stored.isEmpty() ? stored : !override.isEmpty() ? override : client;
                }
                found = new Snapshot(token(account, "ygg", "token"), token(account, "msa", "refresh_token"), clientId(client));
            }
            if (found == null) throw new IOException(login());
            return found;
        } catch (RuntimeException exception) { throw new IOException(login()); }
        catch (IOException exception) {
            // 読み取り失敗の例外に、ファイル本文や認証情報を含めません。
            throw new IOException(login());
        }
    }
    private String prismOverride() throws IOException {
        for (String line : readText(new File(file.getParentFile(), "prismlauncher.cfg")).split("\\r?\\n")) {
            int equals = line.indexOf('=');
            if (equals >= 0 && line.substring(0, equals).trim().equals("MSAClientIDOverride")) return line.substring(equals + 1).trim();
        }
        return "";
    }
    private static String readText(File file) throws IOException {
        // 保存ファイルが巨大化・破損していても、無制限にメモリへ読み込みません。
        try (InputStream input = Files.newInputStream(file.toPath()); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 4194304) throw new IOException("認証情報のファイルが大きすぎます");
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
    private static String audience(String token) throws IOException {
        // IDトークンはクライアントIDの取り出しだけに使い、本人確認はMinecraftのプロフィールで行います。
        if (token.length() > 65536) throw new IOException(SessionAuth.LOGIN);
        String[] parts = token.split("\\.");
        if (parts.length != 3) throw new IOException(SessionAuth.LOGIN);
        JsonObject claims = new JsonParser().parse(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)).getAsJsonObject();
        return clientId(optional(claims, "aud"));
    }
    private static String clientId(String client) throws IOException {
        if (!client.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) throw new IOException(SessionAuth.LOGIN);
        return client;
    }
    private static String token(JsonObject account, String group, String key) {
        JsonObject token = account.getAsJsonObject(group); return token == null ? "" : optional(token, key);
    }
    private static String optional(JsonObject object, String key) { return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : ""; }
    private static String value(String value) { return value == null ? "" : value; }
    private static String compact(String id) { return id.replace("-", ""); }
}
