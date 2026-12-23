package jp.yellowmqo.clientfeatures.skin;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class SkinLoadStateTest {
    @Test public void loadingTimesOutAndALateSuccessfulDownloadStillAppears() {
        long start = 100, timeout = start + TimeUnit.SECONDS.toNanos(30);
        SkinLoadState state = new SkinLoadState(start);
        state.update(false, false, start);
        assertTrue(state.spinning(start)); assertEquals("スキンを読み込み中", state.message(start));
        state.update(false, false, timeout);
        assertFalse(state.spinning(timeout)); assertEquals("スキンを取得できません", state.message(timeout));
        state.update(true, false, timeout + 1);
        assertFalse(state.spinning(timeout + 1)); assertEquals("", state.message(timeout + 1));
    }
    @Test public void cachedSkinIsExplicitlyLabelledAndDoesNotHideTheLoadingTimeout() {
        SkinLoadState state = new SkinLoadState(100);
        state.update(false, true, 100);
        assertTrue(state.spinning(100)); assertEquals("保存済みスキンを表示中", state.message(100));
        long expired = 100 + TimeUnit.SECONDS.toNanos(31);
        state.update(false, false, expired);
        assertFalse(state.spinning(expired)); assertEquals("スキンを取得できません", state.message(expired));
    }
    @Test public void losingAReadySkinStartsANewWaitWithoutReusingTheOldTimeout() {
        SkinLoadState state = new SkinLoadState(0);
        state.update(true, false, 1);
        long later = TimeUnit.MINUTES.toNanos(5);
        state.update(false, false, later);
        assertTrue(state.spinning(later)); assertEquals("スキンを読み込み中", state.message(later));
    }
}
