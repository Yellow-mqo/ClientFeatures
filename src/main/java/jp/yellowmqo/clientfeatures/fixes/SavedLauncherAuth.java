package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;

/** 各ランチャーのクライアントIDで更新し、新しい情報は実行中のメモリだけに保持します。 */
final class SavedLauncherAuth extends SessionAuth {
    private static final class Remembered {
        final LauncherAccount.Snapshot source;
        final String refresh, access;
        Remembered(LauncherAccount.Snapshot source, String refresh, String access) { this.source = source; this.refresh = refresh; this.access = access; }
    }
    private static final Map<String, Remembered> memory = new LinkedHashMap<String, Remembered>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Remembered> entry) { return size() > 16; }
    };
    private final LauncherAccount store;
    private final SessionHttp http;
    SavedLauncherAuth(LauncherAccount store, SessionHttp http) { this.store = store; this.http = http; }
    private Remembered current(LauncherAccount.Snapshot source) {
        synchronized (memory) {
            Remembered saved = memory.get(store.key());
            if (saved != null && saved.source.same(source)) return saved;
            memory.remove(store.key());
            return new Remembered(source, source.refresh, source.access);
        }
    }
    private void remember(LauncherAccount.Snapshot source, String refresh, String access) throws IOException {
        http.check();
        if (!source.same(store.read())) {
            synchronized (memory) { memory.remove(store.key()); }
            throw new IOException(store.kind.title + "側の認証情報が変わりました。もう一度接続してください。");
        }
        synchronized (memory) { memory.put(store.key(), new Remembered(source, refresh, access)); }
    }
    @Override String cached(String rejected) throws IOException {
        LauncherAccount.Snapshot source = store.read();
        String access = current(source).access;
        if (access.isEmpty() || access.equals(rejected)) return null;
        try {
            verify(access); http.check();
            if (!source.same(store.read())) throw new IOException("ランチャー側の認証情報が変わりました。もう一度接続してください。");
            return access;
        } catch (SessionHttp.Failure failure) {
            if (failure.status == 401 || failure.status == 403) return null;
            throw failure;
        }
    }
    @Override String refresh() throws IOException {
        LauncherAccount.Snapshot source = store.read();
        Remembered saved = current(source);
        if (saved.refresh.isEmpty()) throw new IOException(store.login());
        String form = "client_id=" + encode(source.client) + "&grant_type=refresh_token&refresh_token=" + encode(saved.refresh);
        if (store.kind == LauncherAccount.Kind.GD)
            form += "&redirect_uri=" + encode("https://login.microsoftonline.com/common/oauth2/nativeclient");
        JsonObject oauth;
        try {
            oauth = http.request("https://login.microsoftonline.com/consumers/oauth2/v2.0/token", form,
                "application/x-www-form-urlencoded", Collections.emptyMap());
        } catch (SessionHttp.Failure failure) {
            if (failure.status == 400 || failure.status == 401) throw new IOException(store.login());
            throw failure;
        }
        String refresh = oauth.has("refresh_token") ? SessionHttp.string(oauth, "refresh_token") : saved.refresh;
        // 後続の通信が失敗しても、更新済みの情報を次の接続で再利用します。
        remember(source, refresh, "");
        JsonObject properties = ModrinthAuth.object("AuthMethod", "RPS", "SiteName", "user.auth.xboxlive.com",
            "RpsTicket", "d=" + SessionHttp.string(oauth, "access_token"));
        JsonObject body = ModrinthAuth.object("RelyingParty", "http://auth.xboxlive.com", "TokenType", "JWT");
        body.add("Properties", properties);
        JsonObject user = http.json("https://user.auth.xboxlive.com/user/authenticate", body,
            Collections.singletonMap("x-xbl-contract-version", "1"));
        properties = ModrinthAuth.object("SandboxId", "RETAIL");
        JsonArray users = new JsonArray(); users.add(new JsonPrimitive(SessionHttp.string(user, "Token"))); properties.add("UserTokens", users);
        body = ModrinthAuth.object("RelyingParty", "rp://api.minecraftservices.com/", "TokenType", "JWT"); body.add("Properties", properties);
        JsonObject xsts = http.json("https://xsts.auth.xboxlive.com/xsts/authorize", body,
            Collections.singletonMap("x-xbl-contract-version", "1"));
        try {
            String hash = SessionHttp.string(xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject(), "uhs");
            String identity = "XBL3.0 x=" + hash + ";" + SessionHttp.string(xsts, "Token");
            JsonObject minecraft = store.kind == LauncherAccount.Kind.GD
                ? http.json("https://api.minecraftservices.com/authentication/login_with_xbox", ModrinthAuth.object("identityToken", identity), Collections.emptyMap())
                : http.json("https://api.minecraftservices.com/launcher/login", ModrinthAuth.object("xtoken", identity, "platform", "PC_LAUNCHER"), Collections.emptyMap());
            String access = SessionHttp.string(minecraft, "access_token");
            verify(access); remember(source, refresh, access); return access;
        } catch (RuntimeException exception) { throw new IOException(store.login()); }
    }
    private void verify(String access) throws IOException {
        JsonObject profile = http.json("https://api.minecraftservices.com/minecraft/profile", null,
            Collections.singletonMap("Authorization", "Bearer " + access));
        if (!SessionHttp.string(profile, "id").replace("-", "").equalsIgnoreCase(store.id.toString().replace("-", "")))
            throw new IOException("認証されたアカウントが異なるため、セッションの更新を中止しました。");
        name = SessionHttp.string(profile, "name");
    }
    private static String encode(String value) throws UnsupportedEncodingException { return URLEncoder.encode(value, "UTF-8"); }
}
