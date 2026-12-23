package jp.yellowmqo.clientfeatures.fixes;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import jp.yellowmqo.clientfeatures.skin.SkinCache;

/** 同じアカウントの要求を共有し、失敗中も最後に成功した画像を保持します。 */
final class SkinRequests {
    static final long MIN_RETRY = TimeUnit.MINUTES.toMillis(1), REFRESH = TimeUnit.MINUTES.toMillis(30);
    static final int CAPACITY = 128;
    interface Source {
        Image saved(UUID id) throws IOException;
        Image fetch(Input input) throws IOException;
        void save(UUID id, Image image) throws IOException;
    }
    static final class Input {
        final UUID id;
        final String textures;
        Input(UUID id, String textures) { this.id = id; this.textures = textures; }
    }
    static final class Image {
        final SkinCache.Data data;
        final boolean empty;
        java.nio.ByteBuffer portData;
        Image(SkinCache.Data data) { this.data = data; empty = data == null; }
    }
    static final class Entry {
        final UUID id;
        volatile Image image;
        volatile boolean live, busy;
        boolean opened;
        long next;
        int failures;
        Input input;
        Entry(Input input) { id = input.id; this.input = input; }
    }
    static final class Retry extends IOException {
        final long delay;
        final boolean shared;
        Retry(String message, long delay, boolean shared) { super(message); this.delay = delay; this.shared = shared; }
    }
    private final Map<UUID, Entry> entries = new LinkedHashMap<UUID, Entry>(16, .75F, true);
    private final Executor executor;
    private final LongSupplier clock;
    private final Source source;
    private long hostRetry;

    SkinRequests(Executor executor, LongSupplier clock, Source source) {
        this.executor = executor; this.clock = clock; this.source = source;
    }
    synchronized Entry peek(UUID id) { return entries.get(id); }
    synchronized Entry get(Input input) {
        Entry entry = entries.get(input.id);
        if (entry == null) {
            if (entries.size() >= CAPACITY) {
                UUID idle = null;
                for (Entry candidate : entries.values()) if (!candidate.busy) { idle = candidate.id; break; }
                if (idle == null) return null;
                entries.remove(idle);
            }
            entries.put(input.id, entry = new Entry(input));
        } else if (input.textures != null && !input.textures.equals(entry.input.textures)) {
            entry.input = input;
            if (entry.failures == 0) entry.next = 0;
        }
        long now = clock.getAsLong();
        // 制限中でも保存画像は読めるよう、初回のディスク読み込みは許可します。
        if (!entry.busy && (!entry.opened || now >= Math.max(entry.next, hostRetry))) {
            entry.busy = true;
            final Entry requested = entry;
            try { executor.execute(() -> load(requested)); }
            catch (RejectedExecutionException exception) { entry.busy = false; entry.next = now + MIN_RETRY; }
        }
        return entry;
    }
    private void load(Entry entry) {
        try {
            if (!entry.opened) {
                try { entry.image = source.saved(entry.id); }
                catch (IOException exception) { debug("保存スキンを読み込めません", exception); }
                synchronized (this) { entry.opened = true; }
            }
            Input input;
            synchronized (this) {
                if (clock.getAsLong() < Math.max(entry.next, hostRetry)) return;
                input = entry.input;
            }
            Image image = source.fetch(input);
            if (image == null) throw new IOException("スキンの取得結果がありません");
            synchronized (this) {
                entry.image = image; entry.live = true; entry.failures = 0;
                entry.next = clock.getAsLong() + REFRESH;
                if (entry.input != input) entry.next = 0;
            }
            try { source.save(entry.id, image); }
            catch (IOException exception) { debug("取得済みスキンを保存できません", exception); }
        } catch (IOException | RuntimeException exception) {
            synchronized (this) {
                entry.live = false;
                entry.failures = Math.min(5, entry.failures + 1);
                long delay = MIN_RETRY * (1L << (entry.failures - 1));
                if (exception instanceof Retry) {
                    Retry retry = (Retry) exception;
                    delay = Math.max(delay, retry.delay);
                    if (retry.shared) hostRetry = Math.max(hostRetry, clock.getAsLong() + delay);
                }
                entry.next = clock.getAsLong() + delay;
            }
            debug("スキンの再取得は待機時間の後に行います", exception);
        } finally { synchronized (this) { entry.busy = false; } }
    }
    private static void debug(String message, Exception exception) {
        org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/MinecraftFixes").debug(message, exception);
    }
}
