package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SessionHttpTest {
    private static final class Connection extends HttpURLConnection {
        int status = 204;
        String body = "", retry;
        IOException failure;
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        boolean disconnected;
        Connection() throws Exception { super(new URL("https://sessionserver.mojang.com/session/minecraft/join")); }
        @Override public void connect() { }
        @Override public void disconnect() { disconnected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public int getResponseCode() throws IOException { if (failure != null) throw failure; return status; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)); }
        @Override public InputStream getErrorStream() { return getInputStream(); }
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public String getHeaderField(String name) { return name.equalsIgnoreCase("Retry-After") ? retry : null; }
    }
    private SessionHttp http(Connection fake) {
        return new SessionHttp(Proxy.NO_PROXY, () -> true, System.nanoTime() + 25000000000L) {
            @Override HttpURLConnection open(URL url) { return fake; }
        };
    }
    private SessionHttp.Failure failure(Connection connection) throws Exception {
        try { http(connection).join(UUID.randomUUID(), "secret-token", "hash"); fail(); return null; }
        catch (SessionHttp.Failure failure) { assertFalse(failure.getMessage().contains("secret-token")); assertTrue(connection.disconnected); return failure; }
    }
    @Test public void successfulJoinUsesBoundedTimeoutsAndNeverFollowsRedirects() throws Exception {
        Connection connection = new Connection(); http(connection).join(UUID.randomUUID(), "synthetic", "hash");
        assertTrue(connection.disconnected); assertFalse(connection.getInstanceFollowRedirects());
        assertTrue(connection.getReadTimeout() > 0 && connection.getReadTimeout() <= 6000);
        assertTrue(connection.sent.toString("UTF-8").contains("synthetic"));
    }
    @Test public void onlyStructuredSessionRejectionTriggersCredentialRefresh() throws Exception {
        Connection connection = new Connection(); connection.status = 403;
        connection.body = "{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"secret-token\"}";
        assertTrue(failure(connection).invalid);
        connection = new Connection(); connection.status = 403; connection.body = "<html>secret-token</html>";
        assertFalse(failure(connection).invalid);
    }
    @Test public void timeoutsAndServerErrorsRetryButCertificateFailuresDoNot() throws Exception {
        Connection connection = new Connection(); connection.failure = new SocketTimeoutException("secret-token");
        assertTrue(failure(connection).retryable());
        connection = new Connection(); connection.status = 503; connection.body = "<html>secret-token</html>";
        assertTrue(failure(connection).retryable());
        connection = new Connection(); connection.failure = new javax.net.ssl.SSLHandshakeException("secret-token");
        assertFalse(failure(connection).retryable());
    }
    @Test public void rateLimitAndMalformedSuccessResponsesAreHandledWithoutLeakingBodies() throws Exception {
        Connection connection = new Connection(); connection.status = 429; connection.retry = "20";
        assertEquals(20000, failure(connection).retryAfter);
        connection = new Connection(); connection.status = 200; connection.body = "secret-token";
        assertTrue(failure(connection).retryable());
        connection = new Connection(); connection.retry = Long.toString(Long.MAX_VALUE);
        assertTrue(SessionHttp.retryAfter(connection) > 0);
    }
    @Test public void cancellationAndUnapprovedEndpointsNeverOpenAConnection() throws Exception {
        SessionHttp cancelled = new SessionHttp(Proxy.NO_PROXY, () -> false, Long.MAX_VALUE);
        try { cancelled.join(UUID.randomUUID(), "synthetic", "hash"); fail(); } catch (InterruptedIOException expected) { }
        try { new SessionHttp(Proxy.NO_PROXY, () -> true, Long.MAX_VALUE)
            .json("https://example.com/", null, Collections.emptyMap()); fail(); } catch (IOException expected) { }
    }
    @Test public void launcherOAuthAndXboxUserEndpointsUseTheSameRestrictedTransport() throws Exception {
        for (String endpoint : new String[] {"https://login.microsoftonline.com/consumers/oauth2/v2.0/token", "https://user.auth.xboxlive.com/user/authenticate"}) {
            Connection connection = new Connection(); connection.status = 200; connection.body = "{}";
            http(connection).json(endpoint, new com.google.gson.JsonObject(), Collections.emptyMap());
            assertTrue(connection.disconnected); assertFalse(connection.getInstanceFollowRedirects());
        }
    }
}
