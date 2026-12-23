package jp.yellowmqo.clientfeatures.fixes;

import com.google.gson.*;
import java.io.*;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.*;

/** Modrinth Appと同じ認証手順で、保存済みのアカウントを操作なしで更新します。 */
final class ModrinthAuth extends SessionAuth {
    private static final String CLIENT = "00000000402b5328";
    private final File database;
    private final UUID id;
    private final SessionHttp http;
    ModrinthAuth(File database, UUID id, SessionHttp http) { this.database = database; this.id = id; this.http = http; }
    String cached(String rejected) throws IOException {
        ModrinthCredentials stored = ModrinthCredentials.read(database, id);
        if (stored.access.isEmpty() || stored.access.equals(rejected)) return null;
        try { verify(stored.access); return stored.access; }
        catch (SessionHttp.Failure failure) { if (failure.status == 401 || failure.status == 403) return null; throw failure; }
    }
    String refresh() throws IOException {
        ModrinthCredentials stored = ModrinthCredentials.read(database, id);
        if (stored.refresh.isEmpty()) throw new IOException(ModrinthCredentials.LOGIN);
        JsonObject oauth;
        try {
            oauth = http.request("https://login.live.com/oauth20_token.srf",
                "client_id=" + CLIENT + "&grant_type=refresh_token&refresh_token=" + encode(stored.refresh)
                + "&redirect_uri=" + encode("https://login.live.com/oauth20_desktop.srf")
                + "&scope=" + encode("service::user.auth.xboxlive.com::MBI_SSL"),
                "application/x-www-form-urlencoded", Collections.emptyMap());
        } catch (SessionHttp.Failure failure) {
            if (failure.status == 400 || failure.status == 401) throw new IOException(ModrinthCredentials.LOGIN);
            throw failure;
        }
        String nextRefresh = SessionHttp.string(oauth, "refresh_token");
        // 後続の通信が失敗しても、新しく発行された更新情報を失わないようにします。
        stored.rotate(nextRefresh);
        http.check();
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair key = generator.generateKeyPair();
            ECPublicKey pub = (ECPublicKey) key.getPublic();
            JsonObject proof = object("kty", "EC", "x", coordinate(pub.getW().getAffineX()), "y", coordinate(pub.getW().getAffineY()),
                "crv", "P-256", "alg", "ES256", "use", "sig");
            JsonObject deviceProperties = object("AuthMethod", "ProofOfPossession", "Id", "{" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT) + "}",
                "DeviceType", "Win32", "Version", "10.16.0");
            deviceProperties.add("ProofKey", proof);
            JsonObject deviceBody = object("RelyingParty", "http://auth.xboxlive.com", "TokenType", "JWT");
            deviceBody.add("Properties", deviceProperties);
            String device = SessionHttp.string(signed("https://device.auth.xboxlive.com/device/authenticate", deviceBody, key), "Token");
            JsonObject sisuBody = object("AccessToken", "t=" + SessionHttp.string(oauth, "access_token"), "AppId", CLIENT,
                "DeviceToken", device, "Sandbox", "RETAIL", "SiteName", "user.auth.xboxlive.com", "RelyingParty", "http://xboxlive.com");
            sisuBody.add("ProofKey", proof); sisuBody.add("SessionId", JsonNull.INSTANCE); sisuBody.addProperty("UseModernGamertag", true);
            JsonObject sisu = signed("https://sisu.xboxlive.com/authorize", sisuBody, key);
            JsonObject properties = object("SandboxId", "RETAIL", "DeviceToken", device,
                "TitleToken", SessionHttp.string(sisu.getAsJsonObject("TitleToken"), "Token"));
            JsonArray users = new JsonArray(); users.add(new JsonPrimitive(SessionHttp.string(sisu.getAsJsonObject("UserToken"), "Token")));
            properties.add("UserTokens", users);
            JsonObject xstsBody = object("RelyingParty", "rp://api.minecraftservices.com/", "TokenType", "JWT"); xstsBody.add("Properties", properties);
            JsonObject xsts = signed("https://xsts.auth.xboxlive.com/xsts/authorize", xstsBody, key);
            String hash = SessionHttp.string(xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject(), "uhs");
            JsonObject minecraft = http.json("https://api.minecraftservices.com/launcher/login",
                object("platform", "PC_LAUNCHER", "xtoken", "XBL3.0 x=" + hash + ";" + SessionHttp.string(xsts, "Token")), Collections.emptyMap());
            String token = SessionHttp.string(minecraft, "access_token");
            verify(token); http.check();
            long lifetime = 3600;
            if (minecraft.has("expires_in")) lifetime = Math.max(1, Math.min(86400, minecraft.get("expires_in").getAsLong()));
            stored.save(nextRefresh, token, http.serverTime / 1000 + lifetime);
            return token;
        } catch (GeneralSecurityException | RuntimeException exception) {
            throw new IOException("認証情報の更新結果を確認できませんでした。Modrinth Appからログインし直してください。");
        }
    }
    private void verify(String access) throws IOException {
        JsonObject profile = http.json("https://api.minecraftservices.com/minecraft/profile", null,
            Collections.singletonMap("Authorization", "Bearer " + access));
        if (!SessionHttp.string(profile, "id").replace("-", "").equalsIgnoreCase(id.toString().replace("-", "")))
            throw new IOException("認証されたアカウントが異なるため、セッションの更新を中止しました。");
        name = SessionHttp.string(profile, "name");
    }
    private JsonObject signed(String endpoint, JsonObject body, KeyPair key) throws IOException, GeneralSecurityException {
        String payload = body.toString();
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Signature", signature(new java.net.URL(endpoint).getPath(), payload.getBytes(StandardCharsets.UTF_8), key.getPrivate(), http.serverTime));
        if (!endpoint.equals("https://sisu.xboxlive.com/authorize")) headers.put("x-xbl-contract-version", "1");
        return http.request(endpoint, payload, "application/json; charset=utf-8", headers);
    }
    static String signature(String path, byte[] body, PrivateKey key, long milliseconds) throws IOException, GeneralSecurityException {
        long time = (milliseconds / 1000 + 11644473600L) * 10000000L;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(buffer);
        output.writeInt(1); output.writeByte(0); output.writeLong(time); output.writeByte(0);
        output.write("POST".getBytes(StandardCharsets.UTF_8)); output.writeByte(0);
        output.write(path.getBytes(StandardCharsets.UTF_8)); output.writeByte(0); output.writeByte(0);
        output.write(body); output.writeByte(0);
        Signature signer = Signature.getInstance("SHA256withECDSA"); signer.initSign(key); signer.update(buffer.toByteArray());
        byte[] der = signer.sign(), raw = new byte[64];
        int firstLength = der[3] & 255, secondAt = 4 + firstLength, secondLength = der[secondAt + 1] & 255;
        copyInteger(der, 4, firstLength, raw, 0); copyInteger(der, secondAt + 2, secondLength, raw, 32);
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(76).putInt(1).putLong(time).put(raw).array());
    }
    private static void copyInteger(byte[] source, int offset, int length, byte[] target, int targetOffset) {
        int count = Math.min(32, length); System.arraycopy(source, offset + length - count, target, targetOffset + 32 - count, count);
    }
    private static String coordinate(BigInteger value) {
        byte[] encoded = value.toByteArray(), bytes = new byte[32];
        copyInteger(encoded, 0, encoded.length, bytes, 0);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private static String encode(String value) throws UnsupportedEncodingException { return URLEncoder.encode(value, "UTF-8"); }
    static JsonObject object(String... pairs) {
        JsonObject object = new JsonObject(); for (int i = 0; i < pairs.length; i += 2) object.addProperty(pairs[i], pairs[i + 1]); return object;
    }
}
