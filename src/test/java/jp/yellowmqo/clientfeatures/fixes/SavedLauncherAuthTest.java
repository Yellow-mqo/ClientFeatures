package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SavedLauncherAuthTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final UUID id = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String GD_CLIENT = "10000000-0000-4000-8000-000000000002";
    private final class Fixture {
        final LauncherAccount.Kind kind;
        final File root, game, file;
        final LauncherAccount store;
        Fixture(LauncherAccount.Kind kind) throws Exception {
            this.kind = kind; root = temporary.newFolder();
            File instance = new File(root, "instances/Test RTM"); assertTrue(instance.mkdirs());
            game = new File(instance, kind == LauncherAccount.Kind.GD ? "instance" : ".minecraft"); assertTrue(game.mkdir());
            write(new File(instance, kind == LauncherAccount.Kind.GD ? "instance.json" : "instance.cfg"), "{}");
            file = new File(root, kind == LauncherAccount.Kind.GD ? "gdl_conf.db" : "accounts.json");
            if (kind == LauncherAccount.Kind.GD) {
                assertTrue(file.createNewFile());
                LauncherDatabase.query(file, true, "CREATE TABLE Account(uuid TEXT PRIMARY KEY,username TEXT,accessToken TEXT,msRefreshToken TEXT,idToken TEXT)");
                String claims = Base64.getUrlEncoder().withoutPadding().encodeToString(("{\"aud\":\"" + GD_CLIENT + "\"}").getBytes(StandardCharsets.UTF_8));
                LauncherDatabase.query(file, true, "INSERT INTO Account VALUES(?,?,?,?,?)", id.toString(), "Player", "old", "refresh-old", "header." + claims + ".signature");
            } else {
                write(new File(root, kind == LauncherAccount.Kind.PRISM ? "prismlauncher.cfg" : "multimc.cfg"), "[General]\n");
                write(file, json(id.toString(), "MSA", "old", "refresh-old", ""));
            }
            store = LauncherAccount.find(game, id); assertNotNull(store); assertEquals(kind, store.kind);
        }
        void change(String access, String refresh) throws Exception {
            if (kind == LauncherAccount.Kind.GD) LauncherDatabase.query(file, true, "UPDATE Account SET accessToken=?,msRefreshToken=? WHERE uuid=?", access, refresh, id.toString());
            else write(file, json(id.toString(), "MSA", access, refresh, ""));
        }
    }
    private static void write(File file, String text) throws IOException { Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8)); }
    private static String json(String uuid, String type, String access, String refresh, String client) {
        JsonObject account = ModrinthAuth.object("type", type);
        account.add("profile", ModrinthAuth.object("id", uuid.replace("-", ""), "name", "Player"));
        account.add("msa", ModrinthAuth.object("token", "oauth-old", "refresh_token", refresh));
        account.add("ygg", ModrinthAuth.object("token", access));
        if (!client.isEmpty()) account.addProperty("msa-client-id", client);
        JsonArray accounts = new JsonArray(); accounts.add(account);
        JsonObject root = new JsonObject(); root.addProperty("formatVersion", 3); root.add("accounts", accounts); return root.toString();
    }
    private final class FakeHttp extends SessionHttp {
        final Fixture fixture;
        final AtomicBoolean activeFlag;
        final List<String> endpoints = new ArrayList<String>();
        String expectedRefresh = "refresh-old", expectedClient;
        boolean refused, wrongAccount, failAfterOauth, changeDuringProfile, cancelDuringProfile;
        FakeHttp(Fixture fixture) { this(fixture, new AtomicBoolean(true)); }
        FakeHttp(Fixture fixture, AtomicBoolean active) {
            super(Proxy.NO_PROXY, active::get, System.nanoTime() + 25000000000L);
            this.fixture = fixture; activeFlag = active;
            expectedClient = fixture.kind == LauncherAccount.Kind.GD ? GD_CLIENT : fixture.kind.client;
        }
        @Override JsonObject request(String endpoint, String body, String type, Map<String, String> headers) throws IOException {
            check(); endpoints.add(endpoint);
            if (endpoint.equals("https://login.microsoftonline.com/consumers/oauth2/v2.0/token")) {
                if (refused) throw new Failure("拒否された応答本文は表示しません", 400, false, 0);
                assertTrue(body.contains("client_id=" + expectedClient));
                assertTrue(body.contains("grant_type=refresh_token"));
                assertTrue(body.contains("refresh_token=" + expectedRefresh));
                assertEquals(fixture.kind == LauncherAccount.Kind.GD, body.contains("redirect_uri="));
                return ModrinthAuth.object("access_token", "oauth-next", "refresh_token", "refresh-next");
            }
            if (failAfterOauth) throw new Failure("一時的な失敗", 503, false, 0);
            if (endpoint.equals("https://user.auth.xboxlive.com/user/authenticate")) {
                JsonObject sent = new JsonParser().parse(body).getAsJsonObject();
                assertEquals("d=oauth-next", sent.getAsJsonObject("Properties").get("RpsTicket").getAsString());
                assertEquals("1", headers.get("x-xbl-contract-version"));
                return ModrinthAuth.object("Token", "user");
            }
            if (endpoint.equals("https://xsts.auth.xboxlive.com/xsts/authorize")) {
                JsonObject sent = new JsonParser().parse(body).getAsJsonObject();
                assertEquals("user", sent.getAsJsonObject("Properties").getAsJsonArray("UserTokens").get(0).getAsString());
                return new JsonParser().parse("{\"Token\":\"xsts\",\"DisplayClaims\":{\"xui\":[{\"uhs\":\"hash\"}]}}").getAsJsonObject();
            }
            if (endpoint.equals("https://api.minecraftservices.com/launcher/login") || endpoint.equals("https://api.minecraftservices.com/authentication/login_with_xbox")) {
                JsonObject sent = new JsonParser().parse(body).getAsJsonObject();
                assertEquals(fixture.kind == LauncherAccount.Kind.GD, endpoint.endsWith("login_with_xbox"));
                assertEquals("XBL3.0 x=hash;xsts", sent.get(fixture.kind == LauncherAccount.Kind.GD ? "identityToken" : "xtoken").getAsString());
                return ModrinthAuth.object("access_token", "fresh");
            }
            if (endpoint.equals("https://api.minecraftservices.com/minecraft/profile")) {
                try { if (changeDuringProfile) fixture.change("launcher-access", "launcher-refresh"); }
                catch (Exception exception) { throw new AssertionError(exception); }
                if (cancelDuringProfile) activeFlag.set(false);
                return ModrinthAuth.object("id", wrongAccount ? UUID.randomUUID().toString() : id.toString(), "name", "Player");
            }
            throw new AssertionError("予期しない通信先");
        }
    }
    @Test public void allThreeLaunchersRefreshWithoutWritingStoresAndReuseMemoryAcrossConnections() throws Exception {
        for (LauncherAccount.Kind kind : LauncherAccount.Kind.values()) {
            Fixture fixture = new Fixture(kind); byte[] original = Files.readAllBytes(fixture.file.toPath());
            FakeHttp http = new FakeHttp(fixture); SessionAuth auth = SessionAuth.find(fixture.game, id, http);
            assertEquals("fresh", auth.refresh()); assertEquals("Player", auth.name); assertEquals(5, http.endpoints.size());
            assertArrayEquals(original, Files.readAllBytes(fixture.file.toPath()));
            http = new FakeHttp(fixture); auth = SessionAuth.find(fixture.game, id, http);
            assertEquals("fresh", auth.cached("old")); assertEquals(1, http.endpoints.size());
            assertNull(auth.cached("fresh"));
            http.expectedRefresh = "refresh-next"; assertEquals("fresh", auth.refresh());
            assertArrayEquals(original, Files.readAllBytes(fixture.file.toPath()));
        }
    }
    @Test public void cachedLauncherTokensAreVerifiedBeforeUse() throws Exception {
        for (LauncherAccount.Kind kind : LauncherAccount.Kind.values()) {
            Fixture fixture = new Fixture(kind); fixture.change("launcher-new", "refresh-new");
            FakeHttp http = new FakeHttp(fixture); SavedLauncherAuth auth = new SavedLauncherAuth(fixture.store, http);
            assertEquals("launcher-new", auth.cached("old")); assertEquals(1, http.endpoints.size()); assertEquals("Player", auth.name);
            http.wrongAccount = true;
            try { auth.cached("old"); fail(); } catch (IOException expected) { assertTrue(expected.getMessage().contains("異なる")); }
        }
    }
    @Test public void rotatedRefreshSurvivesLaterFailureButIsDiscardedWhenLauncherChanges() throws Exception {
        for (LauncherAccount.Kind kind : LauncherAccount.Kind.values()) {
            Fixture fixture = new Fixture(kind); FakeHttp http = new FakeHttp(fixture); http.failAfterOauth = true;
            try { new SavedLauncherAuth(fixture.store, http).refresh(); fail(); } catch (SessionHttp.Failure expected) { }
            http = new FakeHttp(fixture); http.expectedRefresh = "refresh-next";
            assertEquals("fresh", new SavedLauncherAuth(fixture.store, http).refresh());
            fixture.change("launcher-access", "launcher-refresh");
            http = new FakeHttp(fixture); http.expectedRefresh = "launcher-refresh";
            assertEquals("fresh", new SavedLauncherAuth(fixture.store, http).refresh());
        }
    }
    @Test public void expiredRefreshGuidesLoginInTheOriginatingLauncher() throws Exception {
        for (LauncherAccount.Kind kind : LauncherAccount.Kind.values()) {
            Fixture fixture = new Fixture(kind); FakeHttp http = new FakeHttp(fixture); http.refused = true;
            try { new SavedLauncherAuth(fixture.store, http).refresh(); fail(); }
            catch (IOException expected) { assertEquals(fixture.store.login(), expected.getMessage()); }
            assertEquals(1, http.endpoints.size()); assertEquals("refresh-old", fixture.store.read().refresh);
        }
    }
    @Test public void changedStoreWrongAccountAndCancellationNeverPublishAccessTokens() throws Exception {
        for (LauncherAccount.Kind kind : LauncherAccount.Kind.values()) {
            for (int mode = 0; mode < 3; mode++) {
                Fixture fixture = new Fixture(kind); FakeHttp http = new FakeHttp(fixture);
                http.changeDuringProfile = mode == 0; http.wrongAccount = mode == 1; http.cancelDuringProfile = mode == 2;
                try { new SavedLauncherAuth(fixture.store, http).refresh(); fail(); } catch (IOException expected) { }
                SavedLauncherAuth next = new SavedLauncherAuth(fixture.store, new FakeHttp(fixture));
                assertNull(next.cached(mode == 0 ? "launcher-access" : "old"));
                assertEquals(mode == 0 ? "launcher-access" : "old", fixture.store.read().access);
            }
        }
    }
    @Test public void offlineMissingDuplicateAndUnknownFormatAccountsAreRejected() throws Exception {
        for (LauncherAccount.Kind kind : new LauncherAccount.Kind[] {LauncherAccount.Kind.PRISM, LauncherAccount.Kind.MULTIMC}) {
            Fixture fixture = new Fixture(kind);
            for (String invalid : new String[] {json(id.toString(), "Offline", "old", "refresh", ""),
                json(UUID.randomUUID().toString(), "MSA", "old", "refresh", ""), "{\"formatVersion\":4,\"accounts\":[]}", "not-json-secret"}) {
                write(fixture.file, invalid);
                try { fixture.store.read(); fail(); } catch (IOException expected) { assertEquals(fixture.store.login(), expected.getMessage()); }
            }
            JsonObject root = new JsonParser().parse(json(id.toString(), "MSA", "old", "refresh", "")).getAsJsonObject();
            root.getAsJsonArray("accounts").add(root.getAsJsonArray("accounts").get(0)); write(fixture.file, root.toString());
            try { fixture.store.read(); fail(); } catch (IOException expected) { }
        }
        Fixture gd = new Fixture(LauncherAccount.Kind.GD);
        LauncherDatabase.query(gd.file, true, "UPDATE Account SET msRefreshToken=NULL,idToken=NULL");
        try { gd.store.read(); fail(); } catch (IOException expected) { assertEquals(gd.store.login(), expected.getMessage()); }
    }
    @Test public void savedPrismClientIdAndOverrideTakePriorityOverBuiltInId() throws Exception {
        Fixture fixture = new Fixture(LauncherAccount.Kind.PRISM);
        write(new File(fixture.root, "prismlauncher.cfg"), "[General]\nMSAClientIDOverride=" + GD_CLIENT + "\n");
        assertEquals(GD_CLIENT, fixture.store.read().client);
        write(fixture.file, json(id.toString(), "MSA", "old", "refresh-old", LauncherAccount.Kind.MULTIMC.client));
        assertEquals(LauncherAccount.Kind.MULTIMC.client, fixture.store.read().client);
        FakeHttp http = new FakeHttp(fixture); http.expectedClient = LauncherAccount.Kind.MULTIMC.client;
        assertEquals("fresh", new SavedLauncherAuth(fixture.store, http).refresh());
        write(fixture.file, json(id.toString(), "MSA", "old", "refresh-old", "invalid-secret-client"));
        try { fixture.store.read(); fail(); } catch (IOException expected) { assertFalse(expected.getMessage().contains("secret")); }
    }
    /** 純正ランチャーの保存先の形では、認証の通信をせずに、起動し直すよう案内します。 */
    @Test public void unsupportedLauncherAsksToRestartTheGame() throws Exception {
        File root = temporary.newFolder();
        for (String name : new String[] {"launcher_profiles.json", "launcher_accounts_microsoft_store.json", "launcher_msa_credentials_microsoft_store.bin"})
            write(new File(root, name), "{}");
        FakeHttp http = new FakeHttp(new Fixture(LauncherAccount.Kind.PRISM));
        try { SessionAuth.find(root, id, http); fail(); }
        catch (IOException expected) { assertEquals(SessionAuth.RESTART, expected.getMessage()); }
        assertTrue(http.endpoints.isEmpty());
        assertNull(SessionAuth.class.getResource("/clientfeatures/official-auth.jar"));
    }
    @Test public void originDetectionDoesNotSearchUnrelatedRootsOrGuessFromAccountsAlone() throws Exception {
        Fixture prism = new Fixture(LauncherAccount.Kind.PRISM); Fixture gd = new Fixture(LauncherAccount.Kind.GD);
        assertNull(LauncherAccount.find(temporary.newFolder(), id));
        assertNull(LauncherAccount.find(prism.root, id)); assertNull(LauncherAccount.find(gd.root, id));
        File moved = new File(prism.root, "custom/instances/Test/minecraft"); assertTrue(moved.mkdirs());
        write(new File(moved.getParentFile(), "instance.cfg"), "{}");
        assertEquals(prism.file.getCanonicalFile(), LauncherAccount.find(moved, id).file);
        try { SessionAuth.find(temporary.newFolder(), id, new FakeHttp(prism)); fail(); }
        catch (IOException expected) { assertFalse(expected.getMessage().contains("Modrinth")); }
    }
}
