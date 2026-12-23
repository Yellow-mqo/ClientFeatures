package jp.yellowmqo.clientfeatures.fixes;

import java.io.File;
import java.io.IOException;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class NameLookupTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Deque<Runnable> tasks = new ArrayDeque<Runnable>();
    private final List<String> asked = new ArrayList<String>();
    private final Map<String, Object> answers = new HashMap<String, Object>();
    private long now = 1000000;
    private final UUID alex = UUID.fromString("6ab43178-89fd-4905-97f6-0f67d9d76fd9");

    private NameLookup lookup(File store) {
        return new NameLookup(tasks::add, () -> now, name -> {
            asked.add(name);
            Object answer = answers.get(name.toLowerCase(Locale.ROOT));
            if (answer instanceof IOException) throw (IOException) answer;
            return (UUID) answer;
        }, store);
    }
    private void run() { while (!tasks.isEmpty()) tasks.remove().run(); }

    @Test public void sharesOneLookupPerNameAndKeepsTheResult() {
        answers.put("alex", alex);
        NameLookup lookup = lookup(new File(folder.getRoot(), "names.properties"));
        assertNull(lookup.get("Alex"));
        assertNull(lookup.get("alex"));
        run();
        assertEquals(alex, lookup.get("ALEX"));
        run();
        // 大文字小文字の違いは同じ名前として、1回だけ問い合わせます。
        assertEquals(Collections.singletonList("Alex"), asked);
        assertNull(lookup.get("bad name"));
        assertNull(lookup.get("../x"));
        assertTrue(tasks.isEmpty());
    }

    @Test public void missingNamesAndFailuresWaitBeforeAskingAgain() {
        answers.put("ghost", null);
        answers.put("alex", new IOException("通信できません"));
        NameLookup lookup = lookup(null);
        lookup.get("Ghost"); lookup.get("Alex"); run();
        long start = now;
        now = start + SkinRequests.MIN_RETRY - 1;
        lookup.get("Ghost"); lookup.get("Alex"); run();
        assertEquals(2, asked.size());
        // 通信の失敗は1分後から間隔を延ばして、該当なしは30分後に確認し直します。
        now = start + SkinRequests.MIN_RETRY;
        lookup.get("Ghost"); lookup.get("Alex"); run();
        assertEquals(Arrays.asList("Ghost", "Alex", "Alex"), asked);
        answers.put("alex", alex);
        now = start + NameLookup.MISSING;
        lookup.get("Ghost"); lookup.get("Alex"); run();
        assertEquals(5, asked.size());
        assertEquals(alex, lookup.get("Alex"));
    }

    @Test public void rateLimitDelaysEveryName() {
        answers.put("alex", new SkinRequests.Retry("待機", 120000, true));
        NameLookup lookup = lookup(null);
        lookup.get("Alex"); run();
        now += 60000;
        lookup.get("Steve"); run();
        // 待機の要求は取得先全体に適用し、別の名前も問い合わせません。
        assertEquals(Collections.singletonList("Alex"), asked);
    }

    @Test public void savedResultsAreUsedAfterRestartAndCheckedAgainLater() {
        answers.put("alex", alex);
        File store = new File(folder.getRoot(), "chatlayout/names.properties");
        NameLookup first = lookup(store);
        first.get("Alex"); run(); run();
        assertTrue(store.isFile());
        asked.clear();
        NameLookup second = lookup(store);
        // 保存済みの結果を最初に読み込み、確認期限内なら問い合わせません。
        assertEquals(alex, second.get("Alex"));
        run();
        assertTrue(asked.isEmpty());
        now += NameLookup.FOUND;
        assertEquals(alex, second.get("Alex"));
        run();
        assertEquals(Collections.singletonList("Alex"), asked);
    }
}
