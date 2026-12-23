package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.net.Proxy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ModrinthAuthTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final UUID id = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private File database;
    @Before public void prepare() throws Exception {
        database = temporary.newFile("app.db");
        LauncherDatabase.query(database, true, "CREATE TABLE minecraft_users(uuid TEXT PRIMARY KEY,username TEXT,access_token TEXT,refresh_token TEXT,expires INTEGER,active INTEGER)");
        LauncherDatabase.query(database, true, "INSERT INTO minecraft_users VALUES(?,?,?,?,?,1)", id.toString(), "Player", "old", "refresh-old", "1");
    }
    private final class FakeHttp extends SessionHttp {
        final List<String> endpoints = new ArrayList<String>();
        boolean wrongAccount, refused, failAfterOauth;
        FakeHttp() { super(Proxy.NO_PROXY, () -> true, System.nanoTime() + 25000000000L); }
        @Override JsonObject request(String endpoint, String body, String contentType, Map<String, String> headers) throws IOException {
            endpoints.add(endpoint);
            if (endpoint.contains("oauth20_token")) {
                if (refused) throw new Failure("拒否", 400, false, 0);
                assertTrue(body.contains("refresh_token=refresh-old"));
                return ModrinthAuth.object("refresh_token", "refresh-next", "access_token", "oauth");
            }
            if (failAfterOauth) throw new Failure("通信失敗", 503, false, 0);
            if (endpoint.contains("/device/authenticate")) {
                assertEquals(76, Base64.getDecoder().decode(headers.get("Signature")).length);
                return ModrinthAuth.object("Token", "device");
            }
            if (endpoint.contains("sisu")) {
                JsonObject result = new JsonObject(); result.add("TitleToken", ModrinthAuth.object("Token", "title"));
                result.add("UserToken", ModrinthAuth.object("Token", "user")); return result;
            }
            if (endpoint.contains("xsts")) return new JsonParser().parse("{\"Token\":\"xsts\",\"DisplayClaims\":{\"xui\":[{\"uhs\":\"hash\"}]}}").getAsJsonObject();
            if (endpoint.contains("/launcher/login")) return ModrinthAuth.object("access_token", "fresh", "expires_in", "86400");
            if (endpoint.contains("/minecraft/profile")) return ModrinthAuth.object("id", wrongAccount ? UUID.randomUUID().toString() : id.toString(), "name", "Player");
            throw new AssertionError("予期しない通信先");
        }
    }
    @Test public void fullRefreshRotatesSavedCredentialsAndKeepsOtherAccounts() throws Exception {
        UUID other = UUID.randomUUID();
        LauncherDatabase.query(database, true, "INSERT INTO minecraft_users VALUES(?,?,?,?,?,0)", other.toString(), "Other", "other-access", "other-refresh", "99");
        FakeHttp http = new FakeHttp(); ModrinthAuth auth = new ModrinthAuth(database, id, http);
        assertEquals("fresh", auth.refresh()); assertEquals("Player", auth.name); assertEquals(6, http.endpoints.size());
        ModrinthCredentials result = ModrinthCredentials.read(database, id);
        assertEquals("fresh", result.access); assertEquals("refresh-next", result.refresh);
        assertEquals("other-access", ModrinthCredentials.read(database, other).access);
    }
    @Test public void wrongAccountIsNeverSavedAndRotatedRefreshSurvivesLaterFailure() throws Exception {
        FakeHttp http = new FakeHttp(); http.wrongAccount = true;
        try { new ModrinthAuth(database, id, http).refresh(); fail(); } catch (IOException expected) { }
        assertEquals("old", ModrinthCredentials.read(database, id).access);
        assertEquals("refresh-next", ModrinthCredentials.read(database, id).refresh);
    }
    @Test public void expiredRefreshOnlyAsksForLauncherLoginAndDoesNotDeleteData() throws Exception {
        FakeHttp http = new FakeHttp(); http.refused = true;
        try { new ModrinthAuth(database, id, http).refresh(); fail(); }
        catch (IOException expected) { assertEquals(ModrinthCredentials.LOGIN, expected.getMessage()); }
        assertEquals("refresh-old", ModrinthCredentials.read(database, id).refresh); assertEquals(1, http.endpoints.size());
    }
    @Test public void concurrentLauncherChangesAreNotOverwritten() throws Exception {
        ModrinthCredentials before = ModrinthCredentials.read(database, id);
        LauncherDatabase.query(database, true, "UPDATE minecraft_users SET refresh_token=? WHERE uuid=?", "launcher-new", id.toString());
        try { before.rotate("mod-new"); fail(); } catch (IOException expected) { }
        assertEquals("launcher-new", ModrinthCredentials.read(database, id).refresh);
        try { ModrinthCredentials.read(database, UUID.randomUUID()); fail(); } catch (IOException expected) { }
    }
    @Test public void rotatedRefreshSurvivesCommunicationFailureBeforeMinecraftToken() throws Exception {
        FakeHttp http = new FakeHttp(); http.failAfterOauth = true;
        try { new ModrinthAuth(database, id, http).refresh(); fail(); } catch (SessionHttp.Failure expected) { }
        ModrinthCredentials stored = ModrinthCredentials.read(database, id);
        assertEquals("old", stored.access); assertEquals("refresh-next", stored.refresh);
    }
    @Test public void cachedAccessIsVerifiedWithoutRefreshAndProfilePathLocatesCustomAppRoot() throws Exception {
        LauncherDatabase.query(database, true, "UPDATE minecraft_users SET access_token=? WHERE uuid=?", "cached", id.toString());
        FakeHttp http = new FakeHttp(); ModrinthAuth auth = new ModrinthAuth(database, id, http);
        assertEquals("cached", auth.cached("old")); assertEquals(1, http.endpoints.size());
        File game = new File(temporary.getRoot(), "profiles/My RTM"); assertTrue(game.mkdirs());
        assertEquals(database.getCanonicalFile(), ModrinthCredentials.findDatabase(game));
        assertNull(ModrinthCredentials.findDatabase(temporary.newFolder("unrelated")));
    }
    @Test public void signaturesBindTimestampPathAndExactBody() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC"); generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair key = generator.generateKeyPair(); byte[] body = "{\"text\":\"日本語\"}".getBytes(StandardCharsets.UTF_8);
        byte[] header = Base64.getDecoder().decode(ModrinthAuth.signature("/authorize", body, key.getPrivate(), 1700000000000L));
        ByteBuffer values = ByteBuffer.wrap(header); assertEquals(1, values.getInt()); long timestamp = values.getLong();
        ByteArrayOutputStream payload = new ByteArrayOutputStream(); DataOutputStream output = new DataOutputStream(payload);
        output.writeInt(1); output.writeByte(0); output.writeLong(timestamp); output.writeByte(0);
        output.writeBytes("POST"); output.writeByte(0); output.writeBytes("/authorize"); output.writeByte(0); output.writeByte(0); output.write(body); output.writeByte(0);
        byte[] r = new java.math.BigInteger(1, Arrays.copyOfRange(header, 12, 44)).toByteArray();
        byte[] s = new java.math.BigInteger(1, Arrays.copyOfRange(header, 44, 76)).toByteArray();
        ByteArrayOutputStream der = new ByteArrayOutputStream(); der.write(48); der.write(r.length + s.length + 4);
        der.write(2); der.write(r.length); der.write(r); der.write(2); der.write(s.length); der.write(s);
        Signature verifier = Signature.getInstance("SHA256withECDSA"); verifier.initVerify(key.getPublic()); verifier.update(payload.toByteArray());
        assertTrue(verifier.verify(der.toByteArray()));
    }
}
