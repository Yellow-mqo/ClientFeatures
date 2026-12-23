package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** プレイヤー名(MCID)から現在のUUIDを調べ、結果を保存して同じ名前の問い合わせを減らします。 */
final class NameLookup {
    /** 見つかった名前は1日ごとに確認し直します。名前は別のアカウントへ移ることがあるためです。 */
    static final long FOUND = TimeUnit.DAYS.toMillis(1);
    /** 該当するアカウントがない名前は30分後に確認し直します。 */
    static final long MISSING = TimeUnit.MINUTES.toMillis(30);
    static final int CAPACITY = 512;
    interface Resolver { UUID resolve(String name) throws IOException; }
    static final class Name {
        volatile UUID id;
        long next, checked;
        int failures;
        boolean busy;
    }
    private final Map<String, Name> names = new LinkedHashMap<String, Name>(16, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Name> eldest) {
            return size() > CAPACITY && !eldest.getValue().busy;
        }
    };
    private final Executor executor;
    private final LongSupplier clock;
    private final Resolver resolver;
    private final File store;
    private boolean opened;
    private long hostRetry;

    NameLookup(Executor executor, LongSupplier clock, Resolver resolver, File store) {
        this.executor = executor; this.clock = clock; this.resolver = resolver; this.store = store;
    }

    /** わかっているUUIDを返し、必要なら確認を始めます。確認中や該当なしはnullです。 */
    synchronized UUID get(String name) {
        if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) return null;
        if (!opened) {
            opened = true;
            // 保存済みの結果は数KB程度のため、最初の1回だけその場で読み込み、再起動直後の問い合わせを避けます。
            open();
        }
        String key = name.toLowerCase(Locale.ROOT);
        Name entry = names.get(key);
        if (entry == null) names.put(key, entry = new Name());
        long now = clock.getAsLong();
        if (!entry.busy && now >= Math.max(entry.next, hostRetry)) {
            entry.busy = true;
            final Name requested = entry;
            if (!submit(() -> lookup(name, key, requested))) { entry.busy = false; entry.next = now + SkinRequests.MIN_RETRY; }
        }
        return entry.id;
    }

    private boolean submit(Runnable task) {
        try { executor.execute(task); return true; }
        catch (RejectedExecutionException exception) { return false; }
    }

    private void lookup(String name, String key, Name entry) {
        try {
            UUID id = resolver.resolve(name);
            synchronized (this) {
                long now = clock.getAsLong();
                entry.id = id; entry.failures = 0; entry.checked = now;
                entry.next = now + (id != null ? FOUND : MISSING);
            }
            save();
        } catch (IOException | RuntimeException exception) {
            synchronized (this) {
                long now = clock.getAsLong();
                entry.failures = Math.min(5, entry.failures + 1);
                long delay = SkinRequests.MIN_RETRY * (1L << (entry.failures - 1));
                if (exception instanceof SkinRequests.Retry) {
                    delay = Math.max(delay, ((SkinRequests.Retry) exception).delay);
                    hostRetry = Math.max(hostRetry, now + delay);
                }
                entry.next = now + delay;
            }
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Chat Layout").debug("プレイヤー名の確認は待機時間の後に行います", exception);
        } finally {
            synchronized (this) { entry.busy = false; }
        }
    }

    /** 保存済みの結果を読み込みます。確認中の名前の結果は上書きしません。 */
    private void open() {
        if (store == null || !store.isFile()) return;
        Properties saved = new Properties();
        try (Reader reader = new InputStreamReader(new FileInputStream(store), StandardCharsets.UTF_8)) { saved.load(reader); }
        catch (IOException | IllegalArgumentException exception) { return; }
        synchronized (this) {
            for (String key : saved.stringPropertyNames()) {
                if (!key.matches("[a-z0-9_]{1,16}")) continue;
                String[] value = saved.getProperty(key).split(",", 2);
                try {
                    UUID id = UUID.fromString(value[0]);
                    long checked = value.length > 1 ? Long.parseLong(value[1]) : 0;
                    Name entry = names.get(key);
                    if (entry == null) names.put(key, entry = new Name());
                    if (entry.busy || entry.checked > 0) continue;
                    // 保存した結果はすぐ使い、確認の期限を過ぎていれば次に表示するときに確認し直します。
                    entry.id = id; entry.checked = checked; entry.next = checked + FOUND;
                } catch (IllegalArgumentException exception) { /* 壊れた行は読み飛ばします。 */ }
            }
        }
    }

    private void save() {
        if (store == null) return;
        Properties values = new Properties();
        synchronized (this) {
            for (Map.Entry<String, Name> entry : names.entrySet()) {
                Name name = entry.getValue();
                if (name.id != null && name.checked > 0) values.setProperty(entry.getKey(), name.id + "," + name.checked);
            }
        }
        try {
            Files.createDirectories(store.getParentFile().toPath());
            File temporary = new File(store.getPath() + ".tmp");
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(temporary), StandardCharsets.UTF_8)) {
                values.store(writer, "Chat Layout: player name -> UUID");
            }
            Files.move(temporary.toPath(), store.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Chat Layout").debug("プレイヤー名の確認結果を保存できません", exception);
        }
    }
}
