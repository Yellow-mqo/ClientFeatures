package jp.yellowmqo.clientfeatures.xaerocaves;

import org.junit.Test;

import static jp.yellowmqo.clientfeatures.xaerocaves.CaveSampler.SURFACE;
import static org.junit.Assert.*;

public class CaveAutoHeightTest {
    @Test public void smallHeightChangesKeepCurrentLayerAcrossBoundary() {
        CaveAutoHeight height = new CaveAutoHeight();
        assertEquals(63, height.update(63, 0, 0));
        assertEquals(63, height.update(65, 1, 0));
        assertEquals(63, height.update(62, 2, 0));
        assertEquals(66, height.update(66, 3, 0));
        assertEquals(66, height.update(64, 4, 0));
        assertEquals(63, height.update(63, 5, 0));
    }

    @Test public void shortSurfaceAndCaveReadingsDoNotSwitchTheMap() {
        CaveAutoHeight height = new CaveAutoHeight();
        assertEquals(SURFACE, height.update(53, 0, 100));
        assertEquals(SURFACE, height.update(SURFACE, 20, 100));
        assertEquals(SURFACE, height.update(53, 50, 100));
        assertEquals(SURFACE, height.update(54, 149, 100));
        assertEquals(54, height.update(54, 150, 100));
        assertEquals(54, height.update(SURFACE, 1000, 100));
        assertTrue(height.leavingCave());
        assertEquals(54, height.update(53, 1050, 100));
        assertFalse(height.leavingCave());
        assertEquals(54, height.update(SURFACE, 1100, 100));
        assertEquals(54, height.update(SURFACE, 1199, 100));
        assertEquals(SURFACE, height.update(SURFACE, 1200, 100));
        assertFalse(height.leavingCave());
    }

    @Test public void manualSelectionCancelsPendingSwitchAndNewWorldClearsHeight() {
        CaveAutoHeight height = new CaveAutoHeight();
        assertEquals(53, height.update(53, 0, 0));
        height.update(SURFACE, 50, 100);
        height.cancelPending();
        assertEquals(53, height.update(SURFACE, 200, 100));
        height.reset();
        assertFalse(height.leavingCave());
        assertEquals(SURFACE, height.update(53, 300, 100));
    }
}
