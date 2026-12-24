package jp.yellowmqo.clientfeatures.xaerorails;

import java.lang.reflect.Method;
import java.net.URLClassLoader;
import org.junit.Test;
import static org.junit.Assert.*;

/** Xaeroがない環境でも、Xaeroと同じ保存先になることを確かめます。 */
public class RailWorldTest {
    @Test public void singlePlayerNamesMatchTheRealXaero() throws Exception {
        try (URLClassLoader loader = StationMenuTest.loader()) {
            Method real = loader.loadClass("xaero.map.world.MapWorld").getMethod("convertWorldFolderToRootId", int.class, String.class);
            for (String folder : new String[] {"新規ワールド", "New World_1", "[test] a_b", "Multiplayer_x", "World"}) assertEquals(real.invoke(null, 3, folder), RailWorld.single(folder));
        }
    }
    @Test public void serverNamesDropThePortAndTheLastDot() {
        assertEquals("Multiplayer_example.jp", RailWorld.server("example.jp"));
        assertEquals("Multiplayer_example.jp", RailWorld.server("example.jp:25565"));
        assertEquals("Multiplayer_example.jp", RailWorld.server("example.jp."));
        assertEquals("Multiplayer_::1".replace(":", "§"), RailWorld.server("[::1]:25565"));
        assertEquals("Multiplayer_Unknown", RailWorld.server(null));
    }
    /** 0.32.2までに保存した記録のファイル名です。 */
    @Test public void recordsKeepTheirFileNames() {
        assertEquals("d41d8cd9-8f00-3204-a980-0998ecf8427e", RailWorld.stableId(""));
        assertEquals("75bef234-9802-3761-9e26-76d33a38bb7b", RailWorld.stableId(RailWorld.SERVER_MAP));
    }
}
