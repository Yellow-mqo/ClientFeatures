package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class MapZoomTest {
    @Test public void onlyExploredRegionsInViewAreChecked() {
        Map<Long, Integer> explored = new HashMap<Long, Integer>();
        for (int x = -10; x < 10; x++) for (int z = -10; z < 10; z++) explored.put(MapZoom.key(x, z), 64);
        Set<Long> shown = MapZoom.select(explored, -2, 1, -300, -9, 100000);
        assertEquals(new HashSet<Long>(Arrays.asList(MapZoom.key(-2, -10), MapZoom.key(-1, -10), MapZoom.key(0, -10), MapZoom.key(1, -10),
            MapZoom.key(-2, -9), MapZoom.key(-1, -9), MapZoom.key(0, -9), MapZoom.key(1, -9))), shown);
        assertTrue(MapZoom.select(explored, 20, 40, 20, 40, 100).isEmpty());
    }
    /** 広く探索したワールドでは、画面の中央に近い所から上限まで選びます。 */
    @Test public void wideWorldsStayWithinTheBudget() {
        Map<Long, Integer> explored = new HashMap<Long, Integer>();
        for (int x = -50; x <= 50; x++) for (int z = -50; z <= 50; z++) explored.put(MapZoom.key(x, z), 64);
        Set<Long> shown = MapZoom.select(explored, -30, 30, -20, 20, 4096);
        assertEquals(64, shown.size());
        for (long key : shown) assertTrue(Math.hypot((int) (key >> 32), (int) key) < 6);
    }
}
