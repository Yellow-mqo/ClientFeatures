package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.settings.GameSettings;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraLensTest {
    // スライダーとズームの全範囲を確かめるため、110度超の超広角を有効にしておきます。
    @Before public void enableWideLens() { CameraWideLensConfig.use(true); }

    // 超広角が無効なら、画角は110度まで、レンズは110度に当たる焦点距離までで止まります。
    /**
     * 超広角が無効なら、80度を超えても丸みを加えず、方向ごとの描画(影の絞り込みを外す処理・方向ごとの描画履歴)も使いません。
     * 有効なら丸みは80度を超えたとき、方向ごとの描画は110度を超えたときだけ使います。
     */
    @Test public void lensProcessingOnlyWithExperimentalWideLens() {
        CameraWideLensConfig.use(false);
        assertFalse(CameraLens.wide(80.5)); assertFalse(CameraLens.wide(110)); assertEquals(0, CameraLens.curvature(110, 16 / 9.0), 0);
        assertFalse(CameraLens.multiView(100.5)); assertFalse(CameraLens.multiView(110)); assertFalse(CameraLens.multiView(150));
        CameraWideLensConfig.use(true);
        assertFalse(CameraLens.wide(80)); assertTrue(CameraLens.wide(80.5)); assertTrue(CameraLens.curvature(110, 16 / 9.0) > 0);
        assertFalse(CameraLens.multiView(100.5)); assertFalse(CameraLens.multiView(110));
        assertTrue(CameraLens.multiView(110.1)); assertTrue(CameraLens.multiView(180));
    }
    @Test public void standardLensStopsAt110Degrees() {
        CameraWideLensConfig.use(false);
        assertEquals(CameraSettings.STANDARD_MAX_FOV, CameraSettings.maxFov(), 0);
        CameraSettings settings = new CameraSettings(); settings.fov = 70;
        for (int i = 0; i < 500; i++) settings.zoom(-1);
        assertEquals(110, settings.fov, 1e-10);
        settings.focalLength(CameraSettings.MIN_FOCAL_LENGTH);
        assertEquals(110, settings.fov, 1e-10);
        assertEquals(110, CameraSettings.fieldOfView(CameraSettings.minFocalLength()), 1e-9);
        settings.fov = 150; settings.limitFov();
        assertEquals(110, settings.fov, 0);
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        new CameraControls().build(buttons, settings, new CameraNavigation(), 10, 88, 208, () -> {});
        CameraSlider slider = (CameraSlider) find(buttons, 110);
        for (int i = 0; i < 300; i++) slider.adjust(1, false, true);
        assertEquals(110, settings.fov, 1e-10);
        CameraWideLensConfig.use(true);
        assertEquals(CameraSettings.MAX_FOV, CameraSettings.maxFov(), 0);
    }

    @Test public void circularProjectionReachesAFullHemisphereAtEveryAspectRatio() {
        assertEquals(180, CameraSettings.MAX_FOV, 0);
        for (int[] size : new int[][] {{1920, 1080}, {1080, 1080}, {1080, 1920}}) {
            double aspect = (double) size[0] / size[1];
            assertEquals(Math.PI / 2, CameraLens.cornerAngle(180, aspect), 0);
            assertTrue(CameraLens.cornerAngle(179, aspect) < Math.PI / 2);
            double extent = Math.tan(Math.toRadians(CameraLens.renderFov(180, size[0], size[1]) / 2.0));
            assertTrue(extent >= 1);
            assertTrue(extent * aspect >= 1);
        }
        assertEquals(0, CameraLens.curvature(80, 16.0 / 9), 0);
        assertTrue(CameraLens.curvature(180, 16.0 / 9) > 0);
        double previous = 0;
        for (int fov = 80; fov <= 180; fov++) {
            double corner = CameraLens.cornerAngle(fov, 16.0 / 9), curve = CameraLens.curvature(fov, 16.0 / 9);
            double slope = (1 + curve) * Math.sin(corner) / (curve + Math.cos(corner));
            assertTrue(slope + 1e-12 >= previous);
            previous = slope;
        }
    }

    @Test public void switchingInputRebuildsOnlyTheSelectedSliderWithoutChangingTheView() {
        CameraControls controls = new CameraControls(); CameraSettings settings = new CameraSettings();
        CameraNavigation navigation = new CameraNavigation(); List<GuiButton> buttons = new ArrayList<GuiButton>();
        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> { buttons.clear(); controls.build(buttons, settings, navigation, 10, 88, 208, rebuild[0]); };
        settings.fov = 42.123; rebuild[0].run();
        assertNotNull(find(buttons, 110)); assertNull(find(buttons, 111));
        // 設定方法のプルダウンは、表題「レンズ」の下(88 + 12)にあります。
        assertTrue(controls.wheel(20, 108, -1));
        assertTrue(settings.focalLengthMode); assertNull(find(buttons, 110)); assertNotNull(find(buttons, 111));
        assertEquals(42.123, settings.fov, 0);
        assertTrue(controls.wheel(20, 108, 1));
        assertFalse(settings.focalLengthMode); assertNotNull(find(buttons, 110)); assertNull(find(buttons, 111));
        assertEquals(42.123, settings.fov, 0);
    }

    @Test public void extendedRangeAndInputModeSurviveCopiesPresetsAndReloads() {
        for (double fov : new double[] {CameraSettings.MIN_FOV, CameraSettings.MAX_FOV}) {
            CameraProfiles profiles = new CameraProfiles(); profiles.current.fov = fov; profiles.current.focalLengthMode = true;
            int preset = profiles.create("広角と望遠", profiles.current);
            profiles.current.fov = 70; profiles.current.focalLengthMode = false; profiles.apply(preset);
            CameraProfiles loaded = CameraProfiles.read(profiles.properties()); loaded.validate();
            assertEquals(fov, loaded.current.fov, 0); assertTrue(loaded.current.focalLengthMode);
            assertEquals(fov, loaded.presets.get(preset).settings.fov, 0); assertTrue(loaded.presets.get(preset).settings.focalLengthMode);
        }
        Properties legacy = new Properties(); legacy.setProperty("fov", "42.123");
        CameraSettings restored = CameraSettings.read(legacy, "");
        assertFalse(restored.focalLengthMode); assertEquals(42.123, restored.fov, 0);
    }

    @Test public void lensSliderUsesEqualIntervalsAndReachesBothExtremes() {
        CameraControls controls = new CameraControls(); CameraSettings settings = new CameraSettings(); settings.focalLengthMode = true;
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        controls.build(buttons, settings, new CameraNavigation(), 10, 88, 208, () -> {});
        CameraSlider slider = (CameraSlider) find(buttons, 111);
        int left = slider.xPosition + 4, right = slider.xPosition + slider.width - 4, y = slider.yPosition + 10;
        slider.mousePressed(null, left, y); slider.mouseReleased(left, y);
        assertEquals(CameraSettings.MAX_FOV, settings.fov, 1e-10);
        slider.mousePressed(null, right, y); slider.mouseReleased(right, y);
        assertEquals(CameraSettings.MIN_FOV, settings.fov, 1e-10);
        double min = CameraSettings.MIN_FOCAL_LENGTH, max = CameraSettings.MAX_FOCAL_LENGTH;
        for (int quarter = 1; quarter <= 3; quarter++) {
            int x = left + (right - left) * quarter / 4;
            slider.mousePressed(null, x, y); slider.mouseReleased(x, y);
            assertEquals(min + (max - min) * quarter / 4, settings.focalLength(), 0.051);
        }
        settings.focalLength(2000); slider.adjust(1); assertEquals(2000.1, settings.focalLength(), 1e-9);
        settings.focalLength(CameraSettings.MIN_FOCAL_LENGTH); slider.adjust(1);
        assertTrue(settings.focalLength() > CameraSettings.MIN_FOCAL_LENGTH);
        for (int i = 0; i < 300; i++) slider.adjust(-1, false, true);
        assertEquals(CameraSettings.MAX_FOV, settings.fov, 1e-10);
        for (int i = 0; i < 300; i++) slider.adjust(1, false, true);
        assertEquals(CameraSettings.MIN_FOV, settings.fov, 1e-10);
    }

    @Test public void buttonsUseFineStepsWithShiftAndControlMultipliers() {
        for (boolean lensMode : new boolean[] {false, true}) {
            CameraSettings settings = new CameraSettings(); settings.focalLengthMode = lensMode;
            List<GuiButton> buttons = new ArrayList<GuiButton>();
            new CameraControls().build(buttons, settings, new CameraNavigation(), 10, 88, 208, () -> {});
            CameraSlider slider = (CameraSlider) find(buttons, lensMode ? 111 : 110);
            boolean[][] modifiers = {{false, false}, {true, false}, {false, true}, {true, true}};
            double[] increments = {0.1, 1, 10, 10};
            for (int i = 0; i < modifiers.length; i++) {
                if (lensMode) settings.focalLength(50); else settings.fov = 50;
                slider.adjust(1, modifiers[i][0], modifiers[i][1]);
                assertEquals(50 + increments[i], lensMode ? settings.focalLength() : settings.fov, 1e-9);
                slider.adjust(-1, modifiers[i][0], modifiers[i][1]);
                assertEquals(50, lensMode ? settings.focalLength() : settings.fov, 1e-9);
            }
            settings.fov = CameraSettings.MAX_FOV; slider.adjust(lensMode ? -1 : 1, true, true);
            assertEquals(CameraSettings.MAX_FOV, settings.fov, 1e-9);
            settings.fov = CameraSettings.MIN_FOV; slider.adjust(lensMode ? 1 : -1, true, true);
            assertEquals(CameraSettings.MIN_FOV, settings.fov, 1e-9);
        }
    }

    @Test public void wheelZoomUsesProportionalMagnificationAndClampsAtBothEnds() {
        CameraSettings settings = new CameraSettings(); settings.fov = 70;
        settings.zoom(1); double wideDifference = 70 - settings.fov;
        assertEquals(3, wideDifference, 0.2);
        settings.zoom(-1); assertEquals(70, settings.fov, 1e-10);
        settings.focalLength(2000); double original = settings.fov;
        settings.zoom(1); assertEquals(2120, settings.focalLength(), 1e-9);
        assertTrue(original - settings.fov < wideDifference / 10);
        settings.focalLengthMode = true; settings.zoom(-1); assertEquals(original, settings.fov, 1e-10);
        for (int i = 0; i < 500; i++) settings.zoom(1);
        assertEquals(CameraSettings.MIN_FOV, settings.fov, 1e-10);
        for (int i = 0; i < 500; i++) settings.zoom(-1);
        assertEquals(CameraSettings.MAX_FOV, settings.fov, 1e-10);
        assertTrue(CameraSettings.MIN_FOCAL_LENGTH < 2); assertTrue(CameraSettings.MAX_FOCAL_LENGTH > 2000);
    }

    @Test public void wheelAnimationAccumulatesInputAndDependsOnTimeInsteadOfFrameRate() {
        CameraSettings settings = new CameraSettings(); CameraZoom zoom = new CameraZoom();
        zoom.wheel(settings, 1, 0); double first = settings.fov;
        assertEquals(70, zoom.sample(settings.fov, 0), 1e-10);
        double middle = zoom.sample(settings.fov, 60_000_000);
        assertTrue(middle > first && middle < 70);
        zoom.wheel(settings, 1, 60_000_000); double second = settings.fov;
        assertTrue(second < first);
        assertEquals(middle, zoom.sample(settings.fov, 60_000_000), 1e-10);
        assertEquals(second, zoom.sample(settings.fov, 1_000_000_000), 0);
        CameraZoom frequent = new CameraZoom(), infrequent = new CameraZoom(); settings.fov = 70;
        frequent.wheel(settings, 1, 0); settings.fov = 70; infrequent.wheel(settings, 1, 0);
        for (long time = 10_000_000; time <= 100_000_000; time += 10_000_000) frequent.sample(settings.fov, time);
        assertEquals(infrequent.sample(settings.fov, 100_000_000), frequent.sample(settings.fov, 100_000_000), 1e-10);
        assertEquals(42, zoom.sample(42, 1_100_000_000), 0);
    }

    @Test public void previewUsesExtendedAnglesAndRestoresTheOriginalGameSetting() {
        GameSettings game = new GameSettings(); game.fovSetting = 82;
        CameraView view = new CameraView(game); CameraSettings settings = new CameraSettings();
        for (double fov : new double[] {CameraSettings.MIN_FOV, CameraSettings.MAX_FOV}) {
            settings.fov = fov; view.apply(game, settings); assertEquals(fov, game.fovSetting, 0);
        }
        view.restore(game); assertEquals(82, game.fovSetting, 0);
    }

    private static GuiButton find(List<GuiButton> buttons, int id) {
        for (GuiButton button : buttons) if (button.id == id) return button;
        return null;
    }
}
