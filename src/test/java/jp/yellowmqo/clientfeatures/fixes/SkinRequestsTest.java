package jp.yellowmqo.clientfeatures.fixes;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.skin.SkinCache;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SkinRequestsTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final Deque<Runnable> jobs = new ArrayDeque<Runnable>();
    private final Executor executor = jobs::add;
    private long now = 1000;
    private int calls;
    private IOException failure;
    private SkinRequests.Image saved, fetched;
    private final UUID id = UUID.randomUUID();
    private final SkinRequests.Source source = new SkinRequests.Source() {
        @Override public SkinRequests.Image saved(UUID id) { return saved; }
        @Override public SkinRequests.Image fetch(SkinRequests.Input input) throws IOException {
            calls++; if (failure != null) throw failure; return fetched;
        }
        @Override public void save(UUID id, SkinRequests.Image image) { saved = image; }
    };
    private SkinRequests.Input input(UUID id) { return new SkinRequests.Input(id, null); }
    private void run() { while (!jobs.isEmpty()) jobs.remove().run(); }
    static SkinRequests.Image image(int color, boolean slim) throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB); image.setRGB(0, 0, color);
        ByteArrayOutputStream output = new ByteArrayOutputStream(); ImageIO.write(image, "png", output);
        return new SkinRequests.Image(SkinCache.decode(output.toByteArray(), slim));
    }
    @Test public void simultaneousViewsShareOneRequestAndKeepSavedSkinAfterFailure() throws Exception {
        saved = image(0xFF123456, true); failure = new IOException("通信失敗");
        SkinRequests requests = new SkinRequests(executor, () -> now, source);
        SkinRequests.Entry entry = requests.get(input(id));
        for (int i = 0; i < 100; i++) assertSame(entry, requests.get(input(id)));
        assertEquals(1, jobs.size()); run(); assertEquals(1, calls); assertSame(saved, entry.image);
        now += 31000; requests.get(input(id)); run(); assertEquals(1, calls); assertSame(saved, entry.image);
        now = entry.next; fetched = image(0xFF654321, false); failure = null;
        requests.get(input(id)); run(); assertEquals(2, calls); assertSame(fetched, entry.image); assertTrue(entry.live);
        assertEquals(now + SkinRequests.REFRESH, entry.next);
    }
    @Test public void rateLimitAlsoPausesOtherAccountsWithoutBlockingTheirDiskCache() throws Exception {
        saved = image(0xFF123456, true);
        SkinRequests.Image previous = saved;
        failure = new SkinRequests.Retry("HTTP 429", 180000, true);
        SkinRequests requests = new SkinRequests(executor, () -> now, source);
        SkinRequests.Entry first = requests.get(input(id)); run();
        SkinRequests.Entry second = requests.get(input(UUID.randomUUID())); run();
        assertEquals(1, calls); assertSame(saved, second.image); assertFalse(second.busy);
        now += 179999; requests.get(input(second.id)); run(); assertEquals(1, calls);
        now++; failure = null; fetched = image(0xFF111111, false);
        requests.get(input(second.id)); run(); assertEquals(2, calls);
        assertSame(previous, first.image); assertSame(fetched, second.image);
    }
    @Test public void repeatedFailuresBackOffAndConfirmedRemovalReplacesSavedSkin() throws Exception {
        saved = image(0xFF123456, false); failure = new IOException("通信失敗");
        SkinRequests requests = new SkinRequests(executor, () -> now, source);
        SkinRequests.Entry entry = requests.get(input(id)); run();
        assertEquals(now + 60000, entry.next);
        now = entry.next; requests.get(input(id)); run(); assertEquals(now + 120000, entry.next);
        now = entry.next; failure = null; fetched = new SkinRequests.Image(null);
        requests.get(input(id)); run(); assertTrue(entry.image.empty); assertSame(fetched, saved);
    }
    @Test public void confirmedRemovalSurvivesRestartAndDoesNotRestoreLegacyTitleImage() throws Exception {
        File directory = new File(temporary.getRoot(), "fixes"), legacy = new File(temporary.getRoot(), "title");
        SkinRequests.Image image = image(0xFF123456, true);
        SkinCache.write(new File(legacy, id + ".skin"), image.data);
        SkinRecovery.Disk disk = new SkinRecovery.Disk(directory, legacy, null, () -> true);
        assertNotNull(disk.saved(id)); disk.save(id, new SkinRequests.Image(null));
        assertTrue(new SkinRecovery.Disk(directory, legacy, null, () -> true).saved(id).empty);
        disk.save(id, image); assertFalse(disk.saved(id).empty); assertTrue(disk.saved(id).data.slim);
    }
    @Test public void accountSwitchesCannotShareImagesAndQueuedWorkIsBounded() throws Exception {
        SkinRequests requests = new SkinRequests(executor, () -> now, source);
        SkinRequests.Entry first = requests.get(input(id));
        SkinRequests.Entry second = requests.get(input(UUID.randomUUID()));
        assertNotSame(first, second);
        for (int i = 2; i < SkinRequests.CAPACITY; i++) assertNotNull(requests.get(input(UUID.randomUUID())));
        assertNull(requests.get(input(UUID.randomUUID()))); assertEquals(SkinRequests.CAPACITY, jobs.size());
    }
    @Test public void readingStatusNeverStartsAnUnrequestedProvider() {
        SkinRequests requests = new SkinRequests(executor, () -> now, source);
        assertNull(requests.peek(id)); assertTrue(jobs.isEmpty()); assertEquals(0, calls);
    }
}
