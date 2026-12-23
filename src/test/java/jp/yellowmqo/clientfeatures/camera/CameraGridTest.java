package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraGridTest {
    @Test public void divisionsPlaceOnlyInteriorLinesWithinTheSelectedCrop() {
        for (int aspect : CameraSettings.ASPECT_ORDER) for (boolean flip : new boolean[] {false, true}) {
            CameraSettings settings = new CameraSettings(); settings.aspect = aspect; settings.flipped = flip;
            int[] crop = settings.crop(853, 481);
            for (int divisions = 2; divisions <= 8; divisions++) {
                check(crop[0], crop[0] + crop[2], divisions);
                check(crop[1], crop[1] + crop[3], divisions);
            }
        }
        assertArrayEquals(new int[] {110, 210}, CameraGrid.positions(10, 310, 3));
        assertEquals(0, CameraGrid.positions(0, 300, 0).length);
        assertEquals(0, CameraGrid.positions(0, 300, 1).length);
        assertArrayEquals(new int[] {11, 12}, CameraGrid.positions(10, 13, 8));
        assertEquals(0, CameraGrid.positions(10, 11, 8).length);
    }
    private static void check(int from, int to, int divisions) {
        int[] lines = CameraGrid.positions(from, to, divisions); assertEquals(divisions - 1, lines.length);
        int previous = from;
        for (int i = 0; i < lines.length; i++) {
            assertTrue(lines[i] > previous && lines[i] < to);
            assertEquals(from + (to - from) * (i + 1) / divisions, lines[i]); previous = lines[i];
        }
    }
    @Test public void defaultsAndInvalidValuesAreSafeAndPresetsRememberTheGrid() {
        assertEquals(0, CameraSettings.read(new Properties(), "").grid);
        for (String invalid : new String[] {"1", "bad", "-1"}) {
            Properties p = new Properties(); p.setProperty("grid", invalid); assertEquals(0, CameraSettings.read(p, "").grid);
        }
        CameraProfiles profiles = new CameraProfiles(); profiles.current.grid = 8;
        int index = profiles.create("8分割の構図", profiles.current);
        CameraProfiles restored = CameraProfiles.read(profiles.properties()); restored.validate(); assertEquals(8, restored.current.grid);
        restored.apply(0); assertEquals(0, restored.current.grid); restored.apply(index); assertEquals(8, restored.current.grid);
        restored.current.grid = 9;
        try { restored.validate(); fail(); } catch (IllegalArgumentException expected) { }
    }
    @Test public void compositionSliderSelectsNoneThroughEightWithoutAddingAnotherRow() {
        CameraControls controls = new CameraControls(); controls.action(new GuiButton(301, 0, 0, ""));
        CameraSettings settings = new CameraSettings(); List<GuiButton> buttons = new ArrayList<GuiButton>();
        // 5行と2つのまとまりの表題が収まる最小の高さ(88 + 5 * 20 + 2 * HEADING)でも、行を増やさずに収めます。
        int bottom = 88 + 5 * 20 + 2 * CameraControls.HEADING;
        controls.build(buttons, settings, new CameraNavigation(), 200, 88, 208, bottom, () -> {});
        GuiButton plus = null, minus = null;
        for (GuiButton button : buttons) {
            assertTrue(button.yPosition + button.height <= bottom);
            if (button.id == 2125) plus = button; if (button.id == 1125) minus = button;
        }
        assertNotNull(plus); assertNotNull(minus); assertEquals(0, settings.grid);
        for (int value = 2; value <= 8; value++) { assertTrue(controls.action(plus)); assertEquals(value, settings.grid); }
        controls.action(plus); assertEquals(8, settings.grid);
        for (int i = 0; i < 7; i++) controls.action(minus);
        assertEquals(0, settings.grid); controls.action(minus); assertEquals(0, settings.grid);
    }
    @Test public void enablingThePreviewGridDoesNotChangeSavedPngPixels() throws Exception {
        CameraSettings settings = new CameraSettings(); CameraGeometry geometry = new CameraGeometry(16, 12, settings, 8192);
        try (CameraRaster raster = new CameraRaster(16, 12)) {
            int[] pixels = new int[16 * 12];
            for (int i = 0; i < pixels.length; i++) pixels[i] = i * 12345 & 0xFFFFFF;
            raster.tile(0, 0, 16, 12, pixels, 16);
            ByteArrayOutputStream plain = new ByteArrayOutputStream(), gridded = new ByteArrayOutputStream();
            CameraPng.write(plain, raster, geometry, settings); settings.grid = 8;
            CameraPng.write(gridded, raster, geometry, settings); assertArrayEquals(plain.toByteArray(), gridded.toByteArray());
        }
    }
}
