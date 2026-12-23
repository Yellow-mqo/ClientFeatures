package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.settings.GameSettings;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraReturnTest {
    @Test public void repeatedFocusChangesKeepTheSameCameraUntilOpeningCompletes() {
        CameraReturn returning = new CameraReturn(); CameraScreen screen = new CameraScreen(null);
        Object world = new Object(), player = new Object(); returning.remember(screen, world, player);
        assertTrue(returning.valid(world, player, true, true));
        assertSame(screen, returning.owner()); assertSame(screen, returning.owner());
        returning.forget(new CameraScreen(null)); assertSame(screen, returning.owner());
        returning.forget(screen); assertNull(returning.owner()); assertFalse(returning.valid(world, player, true, true));
    }
    @Test public void disconnectRespawnDimensionChangeDeathAndDisableInvalidateTheReturn() {
        CameraReturn returning = new CameraReturn(); Object world = new Object(), player = new Object();
        returning.remember(new CameraScreen(null), world, player);
        assertFalse(returning.valid(null, player, true, true)); assertFalse(returning.valid(world, null, true, true));
        assertFalse(returning.valid(new Object(), player, true, true)); assertFalse(returning.valid(world, new Object(), true, true));
        assertFalse(returning.valid(world, player, false, true)); assertFalse(returning.valid(world, player, true, false));
    }
    @Test public void optionsChangedWhileSuspendedBecomeTheNewRestorePoint() {
        GameSettings game = new GameSettings(); game.fovSetting = 82; game.hideGUI = false; game.viewBobbing = true; game.thirdPersonView = 1;
        CameraView original = new CameraView(game); CameraSettings camera = new CameraSettings(); camera.fov = 40;
        original.apply(game, camera); assertEquals(40, game.fovSetting, 0); original.restore(game);
        assertEquals(82, game.fovSetting, 0); game.fovSetting = 95; game.viewBobbing = false; game.thirdPersonView = 2;
        CameraView resumed = new CameraView(game); resumed.apply(game, camera); resumed.restore(game);
        assertEquals(95, game.fovSetting, 0); assertFalse(game.viewBobbing); assertEquals(2, game.thirdPersonView); assertFalse(game.hideGUI);
    }
}
