package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraShutterTest {
    @Test public void movingBrightObjectLeavesAContinuousTrailAfterTwoFrames() throws Exception {
        int width = 96, height = 64;
        int[] first = new int[width * height], second = new int[first.length];
        for (int y = 23; y < 41; y++) {
            java.util.Arrays.fill(first, y * width + 16, y * width + 28, 0xFF8040);
            java.util.Arrays.fill(second, y * width + 48, y * width + 60, 0xFF8040);
        }
        java.util.List<CameraShutterCapture.Frame> frames = java.util.Arrays.asList(
            new CameraShutterCapture.Frame(0, first), new CameraShutterCapture.Frame(1_000_000_000, second));
        try (CameraRaster result = new CameraShutterBlur(width, height).render(frames, 1)) {
            int[] row = new int[width];
            result.read(0, height / 2, width, row);
            assertEquals(0, row[5]);
            assertEquals(0, row[80]);
            for (int x = 24; x < 53; x++) assertTrue("x=" + x + ": " + (row[x] >> 16), (row[x] >> 16) > 22);
        }
    }

    @Test public void shadowReuseIsLimitedToAuxiliaryPreviewPasses() throws Exception {
        java.lang.reflect.Field multi = CameraWorldRender.class.getDeclaredField("multiView");
        multi.setAccessible(true);
        java.lang.reflect.Field capture = CameraCaptureRenderer.class.getDeclaredField("active");
        capture.setAccessible(true);
        Object original = new Object(), distance = new Object();
        try {
            multi.setBoolean(null, true);
            assertSame(distance, CameraWorldRender.shadowCulling(original, distance));
            assertFalse(CameraWorldRender.reuseShadows(false));
            CameraWorldRender.auxiliary(true);
            assertTrue(CameraWorldRender.reuseShadows(false));
            assertFalse(CameraWorldRender.reuseShadows(true));
            capture.setBoolean(null, true);
            assertFalse(CameraWorldRender.reuseShadows(false));
            assertSame(original, CameraWorldRender.shadowCulling(original, distance));
        } finally {
            capture.setBoolean(null, false);
            CameraWorldRender.frame(null);
        }
        assertFalse(CameraWorldRender.reuseShadows(false));
        assertSame(original, CameraWorldRender.shadowCulling(original, distance));
    }

    @Test public void fastObjectLeavesAContinuousTrailInsteadOfSeparateCopies() throws Exception {
        // 1フレームの間に物の幅より大きく動いても、追える範囲(約120 px)なら前後の画像を重ねるだけにせず、つながった軌跡にします。
        int width = 640, height = 96, size = 48, shift = 100;
        List<CameraShutterCapture.Frame> frames = new ArrayList<>();
        for (int frame = 0; frame < 3; frame++) {
            int[] pixels = new int[width * height];
            int left = 40 + frame * shift;
            for (int y = 24; y < 72; y++) for (int x = left; x < left + size; x++)
                pixels[y * width + x] = ((x - left) / 6 + (y / 6)) % 2 == 0 ? 0xF0C080 : 0x806040;
            frames.add(new CameraShutterCapture.Frame(frame * 500_000_000L, pixels));
        }
        try (CameraRaster result = new CameraShutterBlur(width, height).render(frames, 1)) {
            int[] row = new int[width];
            result.read(0, height / 2, width, row);
            int lowest = 255;
            for (int x = 40 + size; x < 40 + 2 * shift; x++) lowest = Math.min(lowest, row[x] >> 16 & 255);
            // 軌跡の途中に、何も写らない隙間を作りません。
            assertTrue("最も暗い位置の赤: " + lowest, lowest > 40);
            assertEquals(0, row[10]);
            assertEquals(0, row[width - 10]);
        }
    }

    @Test public void cameraPanKeepsRepeatedLinesStraightAndTrailsUniform() throws Exception {
        int width = 192, height = 128;
        for (int shift : new int[] {18, -18}) {
            int[] before = new int[width * height], after = new int[before.length];
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                before[y * width + x] = repeatingScene(x, y);
                after[y * width + x] = repeatingScene(x - shift, y);
            }
            List<CameraShutterCapture.Frame> frames = java.util.Arrays.asList(
                new CameraShutterCapture.Frame(0, before), new CameraShutterCapture.Frame(1_000_000_000, after));
            try (CameraRaster result = new CameraShutterBlur(width, height).render(frames, 1)) {
                int[] row = new int[width];
                for (int y = 16; y < height - 16; y++) {
                    result.read(0, height - 1 - y, width, row);
                    for (int x = 32; x < width - 32; x++) {
                        double light = 0;
                        for (int sample = 0; sample < 144; sample++) {
                            double position = x - shift * (sample + 0.5) / 144;
                            int left = (int) Math.floor(position);
                            double fraction = position - left;
                            light += linear(repeatingScene(left, y) & 255) * (1 - fraction)
                                + linear(repeatingScene(left + 1, y) & 255) * fraction;
                        }
                        double value = light / 144;
                        int expected = (int) Math.round(255 * (value <= 0.0031308 ? 12.92 * value
                            : 1.055 * Math.pow(value, 1 / 2.4) - 0.055));
                        assertEquals("shift=" + shift + ", x=" + x + ", y=" + y, expected, row[x] & 255, 3);
                    }
                }
            }
        }
    }

    private static int repeatingScene(int x, int y) {
        int c = Math.floorMod(x, 32) < 4 ? 240 : 24;
        if (y % 29 < 3) c = 160;
        if (x >= 71 && x <= 74) c = 255;
        if ((x * 7 + y * 11) % 83 < 3) c = Math.min(255, c + 20);
        return c * 0x010101;
    }

    private static double linear(int c) {
        double value = c / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    @Test public void exposureIntegratesLightEquallyInBothTimeDirections() throws Exception {
        int black = 0, white = 0xFFFFFF;
        for (boolean reversed : new boolean[] {false, true}) {
            List<CameraShutterCapture.Frame> frames = java.util.Arrays.asList(
                new CameraShutterCapture.Frame(0, new int[] {reversed ? white : black}),
                new CameraShutterCapture.Frame(1_000_000_000, new int[] {reversed ? black : white}));
            try (CameraRaster raster = new CameraShutterBlur(1, 1).render(frames, 1)) {
                int[] pixel = new int[1];
                raster.read(0, 0, 1, pixel);
                assertEquals(0xBCBCBC, pixel[0]);
            }
        }
    }
    @Test public void shutterPresetsKeepBrightnessAndNavigationIndependent() {
        CameraProfiles profiles = new CameraProfiles(); profiles.current.shutter = true; profiles.current.shutterSpeed = 12;
        profiles.current.exposure = 100; profiles.navigation.followMode = FollowMode.VEHICLE_VIEW;
        int preset = profiles.create("流し撮り", profiles.current);
        profiles.current.shutter = false; profiles.navigation.followMode = FollowMode.OFF; profiles.apply(preset);
        assertEquals(FollowMode.OFF, profiles.navigation.followMode);
        profiles.navigation.followMode = FollowMode.VEHICLE_VIEW;
        CameraProfiles loaded = CameraProfiles.read(profiles.properties()); loaded.validate();
        assertTrue(loaded.current.shutter); assertEquals(0.5, loaded.current.shutterSeconds(), 0);
        assertEquals(2, loaded.current.gain(), 0); assertEquals(FollowMode.VEHICLE_VIEW, loaded.navigation.followMode);
        assertFalse(CameraSettings.read(new Properties(), "").shutter);
        assertEquals(FollowMode.OFF, CameraNavigation.read(new Properties()).followMode);
        Properties invalid = new Properties(); invalid.setProperty("shutterSpeed", "999");
        assertEquals(2, CameraSettings.read(invalid, "").shutterSeconds(), 0);
        invalid.setProperty("shutterSpeed", "broken"); assertEquals(1.0 / 30, CameraSettings.read(invalid, "").shutterSeconds(), 0);
    }
    @Test public void timeWeightedExposurePreservesConstantColorAtDifferentFrameRates() {
        for (long interval : new long[] {8_333_333, 16_666_667, 50_000_000, 170_000_000}) {
            CameraShutterTiming timing = new CameraShutterTiming(0.5); timing.sample(0);
            double total = 0, color = 0;
            for (long now = interval; !timing.finished(); now += interval) {
                double[] weights = timing.sample(now); double weight = weights[0] + weights[1];
                total += weight; color += weight * 137;
            }
            assertEquals(0.5, total, 1e-10); assertEquals(137, color / total, 1e-10);
        }
    }
    @Test public void movingColorIntegratesAcrossIrregularFramesAndCutsOffAtTheShutterTime() {
        CameraShutterTiming timing = new CameraShutterTiming(1); timing.sample(0);
        long[] samples = {70_000_000, 210_000_000, 610_000_000, 1_100_000_000};
        double before = 0, sum = 0, total = 0;
        for (long now : samples) {
            double after = now / 1_000_000_000.0;
            double[] weights = timing.sample(now);
            sum += weights[0] * (64 + 128 * before) + weights[1] * (64 + 128 * after);
            total += weights[0] + weights[1]; before = after;
        }
        assertTrue(timing.finished()); assertEquals(1, total, 1e-10); assertEquals(128, sum / total, 1e-10);
        assertArrayEquals(new double[] {0, 0}, timing.sample(2_000_000_000), 0);
    }
    @Test public void fasterShuttersReduceBlurEvenWhenTheNextFrameArrivesLate() {
        CameraShutterTiming fast = new CameraShutterTiming(1.0 / 8000), slow = new CameraShutterTiming(1.0 / 30);
        fast.sample(0); slow.sample(0);
        double[] f = fast.sample(50_000_000), s = slow.sample(50_000_000);
        assertTrue(f[1] / (f[0] + f[1]) < s[1] / (s[0] + s[1]));
        assertEquals(1.0 / 8000, f[0] + f[1], 1e-12);
        CameraShutterTiming wrapped = new CameraShutterTiming(0.5); long start = Long.MAX_VALUE - 100;
        wrapped.sample(start); wrapped.sample(start + 500_000_000L); assertTrue(wrapped.finished());
    }
    @Test public void followPreservesOffsetManualAdjustmentsAndOrientationWithoutToggleJumps() {
        CameraFollow follow = new CameraFollow(); CameraMotion camera = new CameraMotion();
        camera.x = 30; camera.y = 12; camera.z = -10; camera.yaw = 45; camera.pitch = -20;
        follow.update(camera, FollowMode.POSITION, 100, 20, 100, 0, 0); assertEquals(30, camera.x, 0);
        follow.update(camera, FollowMode.POSITION, 110, 25, 95, 90, 45);
        assertEquals(40, camera.x, 0); assertEquals(17, camera.y, 0); assertEquals(-15, camera.z, 0);
        camera.x += 3; follow.update(camera, FollowMode.POSITION, 115, 25, 95, 0, 0); assertEquals(48, camera.x, 0);
        assertEquals(45, camera.yaw, 0); assertEquals(-20, camera.pitch, 0);
        follow.update(camera, FollowMode.OFF, 200, 25, 95, 0, 0);
        follow.update(camera, FollowMode.POSITION, 300, 25, 95, 0, 0);
        assertEquals(48, camera.x, 0);
        follow.update(camera, FollowMode.POSITION, 301, 25, 95, 0, 0);
        assertEquals(49, camera.x, 0);
    }
    @Test public void viewFollowMovesAroundTheCurrentEyeButKeepsCameraOrientationIndependent() {
        CameraFollow follow = new CameraFollow();
        CameraMotion camera = new CameraMotion();
        camera.x = 10; camera.y = 30; camera.z = 23; camera.yaw = 45; camera.pitch = -20;
        follow.update(camera, FollowMode.LIVE_VIEW, 10, 30, 20, 0, 0);
        follow.update(camera, FollowMode.LIVE_VIEW, 11, 31, 19, 90, 30);
        assertEquals(11 - 3 * Math.sqrt(3) / 2, camera.x, 1e-9);
        assertEquals(29.5, camera.y, 1e-9);
        assertEquals(19, camera.z, 1e-9);
        camera.z += 2;
        camera.yaw = -75; camera.pitch = 13;
        follow.update(camera, FollowMode.LIVE_VIEW, 11, 31, 19, 0, 0);
        assertEquals(13, camera.x, 1e-9);
        assertEquals(31, camera.y, 1e-9);
        assertEquals(22, camera.z, 1e-9);
        assertEquals(-75, camera.yaw, 0);
        assertEquals(13, camera.pitch, 0);
        follow.update(camera, FollowMode.POSITION, 30, 40, 50, 120, 40);
        assertEquals(13, camera.x, 1e-9);
        follow.update(camera, FollowMode.POSITION, 33, 39.5, 52, 250, -40);
        assertEquals(16, camera.x, 1e-9);
        assertEquals(30.5, camera.y, 1e-9);
        assertEquals(24, camera.z, 1e-9);
        follow.reset();
        follow.update(camera, FollowMode.POSITION, 100, 40, 100, 0, 0);
        assertEquals(16, camera.x, 1e-9);
    }
    @Test public void toggleWheelIsDirectionalAndDoesNotTouchControlsOutsideItsBounds() {
        final boolean[] value = {false};
        CameraToggle direct = new CameraToggle(1, 0, 0, 100, "切り替え", () -> value[0], next -> value[0] = next);
        assertTrue(direct.wheel(5, 5, 1)); assertTrue(value[0]);
        assertTrue(direct.wheel(5, 5, 1)); assertTrue(value[0]);
        assertTrue(direct.wheel(5, 5, -1)); assertFalse(value[0]);
        CameraControls controls = new CameraControls(); CameraSettings settings = new CameraSettings(); CameraNavigation navigation = new CameraNavigation();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        for (int tab : new int[] {0, 1, 2, 3}) {
            controls.action(new GuiButton(300 + tab, 0, 0, "")); buttons.clear(); controls.build(buttons, settings, navigation, 200, 88, 208, () -> {});
            for (GuiButton button : buttons) if (button instanceof CameraToggle) {
                CameraToggle toggle = (CameraToggle) button; int x = button.xPosition + 1, y = button.yPosition + 1;
                // 操作できない切り替え(追従モードが「なし」のときの視点追従)は、ホイールでも変わりません。
                if (!toggle.enabled) { assertFalse(controls.wheel(x, y, 1)); assertFalse(navigation.followView); continue; }
                assertTrue(controls.wheel(x, y, 1)); assertTrue(controls.wheel(x, y, 1));
                assertTrue(controls.wheel(x, y, -1));
                assertFalse(toggle.wheel(x - 2, y, 1)); toggle.enabled = false;
                assertFalse(toggle.wheel(x, y, 1)); toggle.enabled = true;
            }
        }
        assertEquals(PlayerVisibility.OTHERS_ONLY, settings.playerVisibility); assertFalse(settings.flipped); assertFalse(settings.depthOfField);
        assertFalse(settings.shutter); assertFalse(settings.burst); assertEquals(FollowMode.OFF, navigation.followMode);
        assertEquals(0, settings.exposure); assertEquals(70, settings.fov, 0);
    }
}
