package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class JourneyMapScreensTest {
    // JourneyMap 6.0系のScreenEventHandlerと同じ形の除外一覧を持つ代役です。
    public static final class FakeScreenEventHandler {
        static final List<String> BLACK_LISTED_SCREENS = new ArrayList<String>();
        static { BLACK_LISTED_SCREENS.add("net.minecraft.client.gui.screens.TitleScreen"); }
    }
    public static final class NoListHandler { }

    @Test public void cameraScreenIsAddedToJourneyMapBlacklistOnce() {
        String handler = FakeScreenEventHandler.class.getName();
        assertTrue(JourneyMapScreens.register(handler, CameraScreen.class));
        assertTrue(JourneyMapScreens.register(handler, CameraScreen.class));
        List<String> names = FakeScreenEventHandler.BLACK_LISTED_SCREENS;
        assertEquals(2, names.size());
        assertTrue(names.contains("net.minecraft.client.gui.screens.TitleScreen"));
        assertTrue(names.contains(CameraScreen.class.getName()));
    }
    @Test public void missingOrChangedJourneyMapIsIgnored() {
        assertFalse(JourneyMapScreens.register("journeymap.missing.ScreenEventHandler", CameraScreen.class));
        assertFalse(JourneyMapScreens.register(NoListHandler.class.getName(), CameraScreen.class));
    }
    @Test public void cameraOpensWithoutJourneyMap() {
        assertNotNull(new CameraScreen(null));
    }
}
