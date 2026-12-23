package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SkinHttpTest {
    private final UUID id = UUID.randomUUID();
    private final Deque<FakeConnection> responses = new ArrayDeque<FakeConnection>();
    private final List<URL> urls = new ArrayList<URL>();
    private SkinHttp client() { return new SkinHttp(url -> { urls.add(url); return responses.remove(); }, () -> 0); }
    private String encoded(String textures) {
        return Base64.getEncoder().encodeToString(("{\"textures\":" + textures + "}").getBytes(StandardCharsets.UTF_8));
    }
    private FakeConnection response(int status, byte[] body) throws Exception {
        FakeConnection response = new FakeConnection(status, body); responses.add(response); return response;
    }
    private byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }
    @Test public void resolvesPlayerNamesThroughOfficialLookups() throws Exception {
        // 見つかった名前はUUIDに変換し、見つからない名前はnullにします(取得先は公式のみ)。
        response(200, bytes("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}"));
        assertEquals(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), client().resolve("notch"));
        assertEquals("api.mojang.com", urls.get(0).getHost());
        response(404, bytes("{\"errorMessage\":\"Couldn't find any profile\"}"));
        assertNull(client().resolve("NoSuchName"));
        // 一方の取得先が失敗したら、もう一方の公式の取得先で調べます。
        urls.clear();
        response(500, bytes("error"));
        response(200, bytes("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}"));
        assertNotNull(client().resolve("Notch"));
        assertEquals("api.minecraftservices.com", urls.get(1).getHost());
        // 名前が一致しない応答や不正な名前は使いません。待機の要求は両方の取得先に共通します。
        response(200, bytes("{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Other\"}"));
        response(200, bytes("{}"));
        try { client().resolve("Notch"); fail(); } catch (IOException expected) { /* 別人のUUIDを使いません。 */ }
        try { client().resolve("../profile"); fail(); } catch (IOException expected) { /* URLへ入れられる名前だけを扱います。 */ }
        FakeConnection limited = response(429, bytes("")); limited.retry = "90";
        try { client().resolve("Notch"); fail(); } catch (SkinRequests.Retry retry) { assertEquals(90000, retry.delay); }
        assertTrue(responses.isEmpty());
    }
    @Test public void htmlRateLimitIsRetriedWithoutBeingTreatedAsSkinRemoval() throws Exception {
        FakeConnection response = response(429, bytes("<html>制限中</html>")); response.retry = "120";
        try { client().fetch(new SkinRequests.Input(id, null)); fail(); }
        catch (SkinRequests.Retry retry) { assertEquals(120000, retry.delay); assertTrue(retry.shared); }
        assertTrue(response.disconnected); assertFalse(response.bodyRead);
    }
    @Test public void suppliedTexturesSkipProfileLookupAndKeepSlimMetadata() throws Exception {
        response(200, SkinRequestsTest.image(0xFF123456, true).data.png);
        SkinRequests.Image result = client().fetch(new SkinRequests.Input(id, encoded("{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/"
            + "0123456789abcdef0123456789abcdef\",\"metadata\":{\"model\":\"slim\"}}}")));
        assertTrue(result.data.slim); assertEquals(1, urls.size()); assertEquals("https", urls.get(0).getProtocol());
    }
    @Test public void explicitEmptyTexturesAreSuccessButMalformedProfilesKeepOldSkin() throws Exception {
        assertTrue(client().fetch(new SkinRequests.Input(id, encoded("{}"))).empty);
        for (String invalid : new String[] {"<html>制限中</html>", "{}", "{\"id\":\"" + id.toString().replace("-", "") + "\",\"properties\":[]}"}) {
            response(200, bytes(invalid));
            try { client().fetch(new SkinRequests.Input(id, null)); fail(invalid); }
            catch (IOException expected) { /* 不完全な応答をスキン解除として扱いません。 */ }
        }
    }
    @Test public void untrustedImagesAndRedirectsAreRejected() throws Exception {
        try { client().fetch(new SkinRequests.Input(id, encoded("{\"SKIN\":{\"url\":\"https://example.com/skin.png\"}}"))); fail(); }
        catch (IOException expected) { assertTrue(urls.isEmpty()); }
        response(302, bytes(""));
        try { client().fetch(new SkinRequests.Input(id, null)); fail(); }
        catch (IOException expected) { assertEquals(1, urls.size()); }
    }
    @Test public void retryAfterSupportsSecondsDatesAndInvalidValues() {
        assertEquals(60000, SkinHttp.retryAfter("壊れた指定", 0));
        assertEquals(60000, SkinHttp.retryAfter("-1", 0));
        assertEquals(180000, SkinHttp.retryAfter("180", 0));
        assertEquals(120000, SkinHttp.retryAfter("Thu, 01 Jan 1970 00:02:00 GMT", 0));
    }
    private static final class FakeConnection extends HttpURLConnection {
        final int status; final byte[] body;
        String retry;
        boolean disconnected, bodyRead;
        FakeConnection(int status, byte[] body) throws Exception { super(new URL("https://sessionserver.mojang.com")); this.status = status; this.body = body; }
        @Override public void connect() {}
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() { return status; }
        @Override public String getHeaderField(String name) { return "Retry-After".equals(name) ? retry : null; }
        @Override public long getContentLengthLong() { return body.length; }
        @Override public InputStream getInputStream() { bodyRead = true; return new ByteArrayInputStream(body); }
    }
}
