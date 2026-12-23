package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class LoginRecoveryTest {
    private static final class Fake implements LoginRecovery.Actions {
        final Queue<IOException> failures = new ArrayDeque<IOException>();
        final List<String> tokens = new ArrayList<String>();
        final List<Long> waits = new ArrayList<Long>();
        String cached;
        int reads, refreshes;
        boolean cancelled;
        @Override public void check() throws IOException { if (cancelled) throw new InterruptedIOException("取り消し"); }
        @Override public void join(String token) throws IOException { tokens.add(token); if (!failures.isEmpty()) throw failures.remove(); }
        @Override public String cached(String rejected) { reads++; return cached; }
        @Override public String refresh() { refreshes++; return "fresh"; }
        @Override public void pause(long milliseconds, String status) { waits.add(milliseconds); }
        @Override public void status(String status) { }
    }
    private SessionHttp.Failure invalid() { return new SessionHttp.Failure("無効", 403, true, 0); }
    private SessionHttp.Failure unavailable() { return new SessionHttp.Failure("通信失敗", 503, false, 0); }
    @Test public void normalLoginNeverReadsLauncherCredentials() throws Exception {
        Fake fake = new Fake(); assertEquals("old", LoginRecovery.run("old", true, true, fake));
        assertEquals(0, fake.reads); assertEquals(0, fake.refreshes); assertTrue(fake.waits.isEmpty());
    }
    @Test public void transientFailuresRetryTwiceWithoutReauthentication() throws Exception {
        Fake fake = new Fake(); fake.failures.add(unavailable()); fake.failures.add(unavailable());
        assertEquals("old", LoginRecovery.run("old", true, true, fake));
        assertEquals(Arrays.asList(1000L, 2000L), fake.waits); assertEquals(3, fake.tokens.size()); assertEquals(0, fake.reads);
    }
    @Test public void prolongedOutageStopsAndRetryAfterIsRespected() throws Exception {
        Fake fake = new Fake(); fake.failures.add(new SessionHttp.Failure("待機", 429, false, 7000));
        fake.failures.add(unavailable()); fake.failures.add(unavailable()); fake.failures.add(unavailable());
        try { LoginRecovery.run("old", true, true, fake); fail(); } catch (SessionHttp.Failure expected) { }
        assertEquals(3, fake.tokens.size()); assertEquals(Arrays.asList(7000L, 2000L), fake.waits);
    }
    @Test public void cachedTokenIsPreferredAndRefreshIsNotNeeded() throws Exception {
        Fake fake = new Fake(); fake.cached = "cached"; fake.failures.add(invalid());
        assertEquals("cached", LoginRecovery.run("old", true, true, fake));
        assertEquals(Arrays.asList("old", "cached"), fake.tokens); assertEquals(0, fake.refreshes);
    }
    @Test public void rejectedCacheTriggersOnlyOneRefresh() throws Exception {
        Fake fake = new Fake(); fake.cached = "cached"; fake.failures.add(invalid()); fake.failures.add(invalid()); fake.failures.add(invalid());
        try { LoginRecovery.run("old", true, true, fake); fail(); }
        catch (IOException expected) { assertEquals(SessionAuth.LOGIN, expected.getMessage()); }
        assertEquals(Arrays.asList("old", "cached", "fresh"), fake.tokens); assertEquals(1, fake.refreshes);
    }
    @Test public void disabledSettingsAndPermanentFailuresNeverRetry() throws Exception {
        Fake fake = new Fake(); fake.failures.add(invalid());
        try { LoginRecovery.run("old", false, true, fake); fail(); } catch (IOException expected) { }
        assertEquals(0, fake.reads); assertTrue(fake.waits.isEmpty());
        fake = new Fake(); fake.failures.add(unavailable());
        try { LoginRecovery.run("old", true, false, fake); fail(); } catch (IOException expected) { }
        assertTrue(fake.waits.isEmpty());
        fake = new Fake(); fake.failures.add(new SessionHttp.Failure("証明書", 495, false, 0));
        try { LoginRecovery.run("old", true, true, fake); fail(); } catch (IOException expected) { }
        assertEquals(1, fake.tokens.size());
    }
    @Test public void cancellationStopsBeforeAnyAuthenticationRequest() throws Exception {
        Fake fake = new Fake(); fake.cancelled = true;
        try { LoginRecovery.run("old", true, true, fake); fail(); } catch (InterruptedIOException expected) { }
        assertTrue(fake.tokens.isEmpty()); assertEquals(0, fake.reads);
    }
}
