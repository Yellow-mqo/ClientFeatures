package jp.yellowmqo.clientfeatures.camera;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.gui.GuiButton;
import org.junit.Test;
import static org.junit.Assert.*;

// 画像と映像の大きさを、サイズ(短い辺のpx)と倍率(%)のどちらでも指定できることを確かめます。
public class CameraSizeTest {
    private static final int[][] WINDOWS = {{2434, 1369}, {2054, 1369}, {1920, 1080}, {854, 480}, {4108, 2738}, {700, 1300}};

    @Test public void fixedSizesGiveTheExactShortSideAndDrawEnoughPixels() {
        for (int[] window : WINDOWS) for (int size : CameraSettings.SIZES) for (int aspect = 0; aspect < 9; aspect++) for (boolean flipped : new boolean[] {false, true}) {
            CameraSettings settings = new CameraSettings(); settings.aspect = aspect; settings.flipped = flipped; settings.sized = true; settings.size = size;
            CameraGeometry geometry = new CameraGeometry(window[0], window[1], settings, 16384);
            String label = window[0] + "x" + window[1] + " " + settings.aspectLabel() + " " + size;
            assertEquals(label, size, Math.min(geometry.outputWidth, geometry.outputHeight));
            assertEquals(label, settings.ratio(window[0], window[1]), geometry.outputWidth / (double) geometry.outputHeight, 0.005);
            assertTrue(label, geometry.renderWidth >= window[0] && geometry.renderHeight >= window[1]);
            assertEquals(label, window[0] / (double) window[1], geometry.renderWidth / (double) geometry.renderHeight, 0.005);
            // 描いた範囲は保存する大きさ以上で、広げたときは丸めの1 px以内で一致します。
            assertTrue(label, geometry.crop[2] >= geometry.outputWidth - 1 && geometry.crop[3] >= geometry.outputHeight - 1);
            if (geometry.renderWidth != window[0]) {
                assertEquals(label, geometry.outputWidth, geometry.crop[2], 1); assertEquals(label, geometry.outputHeight, geometry.crop[3], 1);
            }
        }
    }

    @Test public void fixedSizesIncludeTheBlackBars() {
        for (int size : CameraSettings.SIZES) for (int mode = 1; mode <= 2; mode++) for (int aspect = 0; aspect < 9; aspect++) {
            CameraSettings settings = new CameraSettings(); settings.sized = true; settings.size = size; settings.barMode = mode; settings.aspect = aspect;
            CameraGeometry geometry = new CameraGeometry(2434, 1369, settings, 16384);
            assertEquals(mode == 1 ? size * 16 / 9 : size, geometry.outputWidth);
            assertEquals(mode == 1 ? size : size * 16 / 9, geometry.outputHeight);
            assertTrue(geometry.contentWidth == geometry.outputWidth || geometry.contentHeight == geometry.outputHeight);
            assertTrue(geometry.contentWidth <= geometry.outputWidth && geometry.contentHeight <= geometry.outputHeight);
        }
    }

    @Test public void videoIsIndependentOfThePhotoAndCanShrink() {
        CameraSettings settings = new CameraSettings(); settings.aspect = 1; settings.flipped = true; settings.barMode = 1; settings.scale = 400;
        CameraVideo video = new CameraVideo();
        CameraGeometry geometry = CameraGeometry.video(2434, 1369, settings, video);
        assertArrayEquals(settings.crop(2434, 1369), geometry.crop);
        assertSize(770, 1369, geometry); assertEquals(2434, geometry.renderWidth);
        video.scale = 50; geometry = CameraGeometry.video(2434, 1369, settings, video);
        assertSize(385, 685, geometry); assertEquals("縮めるときは、画面の大きさのまま描きます", 2434, geometry.renderWidth);
        video.scale = 200; geometry = CameraGeometry.video(2434, 1369, settings, video);
        assertSize(1540, 2738, geometry); assertEquals(4868, geometry.renderWidth);
        video.sized = true; geometry = CameraGeometry.video(2434, 1369, settings, video);
        assertSize(1080, 1920, geometry); assertEquals(1920, geometry.renderHeight);
        video.size = 720; geometry = CameraGeometry.video(4108, 2738, settings, video);
        assertSize(720, 1280, geometry); assertEquals(4108, geometry.renderWidth);
    }
    private static void assertSize(int width, int height, CameraGeometry geometry) {
        assertEquals(width, geometry.outputWidth); assertEquals(height, geometry.outputHeight);
    }

    @Test public void settingsAreSavedAndOlderValuesAreKept() {
        CameraProfiles profiles = new CameraProfiles();
        assertFalse(profiles.current.sized); assertFalse(profiles.video.sized); assertEquals(100, profiles.video.scale);
        profiles.current.sized = true; profiles.current.size = 4320; profiles.video.sized = true; profiles.video.size = 1440; profiles.video.scale = 25;
        CameraProfiles loaded = CameraProfiles.read(profiles.properties());
        assertTrue(loaded.current.sized); assertEquals(4320, loaded.current.size);
        assertTrue(loaded.video.sized); assertEquals(1440, loaded.video.size); assertEquals(25, loaded.video.scale);
        // プリセットを読み込んでも、映像の大きさは変わりません。
        loaded.apply(0);
        assertFalse(loaded.current.sized); assertTrue(loaded.video.sized);
        // 0.21.0の「Spoutの画質」は、同じ大きさのサイズ指定になります。
        Properties legacy = new Properties(); legacy.setProperty(CameraVideo.LEGACY_QUALITY_KEY, "2160");
        assertTrue(CameraVideo.read(legacy).sized); assertEquals(2160, CameraVideo.read(legacy).size);
        legacy.setProperty(CameraVideo.LEGACY_QUALITY_KEY, "0");
        assertFalse(CameraVideo.read(legacy).sized); assertEquals(1080, CameraVideo.read(legacy).size);
        Properties invalid = new Properties(); invalid.setProperty("camera.video.size", "999"); invalid.setProperty("camera.video.scale", "x");
        assertEquals(1080, CameraVideo.read(invalid).size); assertEquals(100, CameraVideo.read(invalid).scale);
    }

    /** サイズ指定のない以前の位置記録は、倍率の指定として復元します。 */
    @Test public void olderPositionSnapshotsRestoreTheScale() {
        CameraProfiles profiles = new CameraProfiles(); profiles.current.sized = true;
        Properties snapshot = new Properties(); snapshot.setProperty("camera.current.scale", "200");
        CameraPositionSettings.restore(profiles, snapshot);
        assertFalse(profiles.current.sized); assertEquals(200, profiles.current.scale);
        // 大きさを記録していない位置では、今の指定を保ちます。
        profiles.current.sized = true; snapshot.clear(); snapshot.setProperty("camera.current.fov", "50.0");
        CameraPositionSettings.restore(profiles, snapshot);
        assertTrue(profiles.current.sized);
    }

    @Test public void panelSwitchesTheListBetweenSizesAndScales() {
        CameraControls controls = new CameraControls(); controls.action(new GuiButton(301, 0, 0, ""));
        CameraSettings settings = new CameraSettings(); CameraVideo video = new CameraVideo();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        controls.build(buttons, settings, new CameraNavigation(), video, 8, 88, 208, 224, () -> {});
        int[][] rows = {{141, 116}, {142, 143}};
        for (int[] row : rows) {
            GuiButton toggle = button(buttons, row[0]), list = button(buttons, row[1]);
            assertEquals(toggle.yPosition, list.yPosition); assertEquals(8, toggle.xPosition); assertEquals(8 + 208, list.xPosition + list.width);
            assertTrue(toggle.xPosition + toggle.width <= list.xPosition);
            assertTrue(list.yPosition + list.height <= 224);
        }
        // 1920x1080の画面(GUIの高さ270)でも、スクロールせずに全部の段が収まります。
        assertFalse(buttons.stream().anyMatch(button -> button.id == 133));
        wheel(controls, button(buttons, 116), -1); assertEquals(125, settings.scale); assertEquals(1080, settings.size);
        assertTrue(button(buttons, 141).mousePressed(null, 10, button(buttons, 141).yPosition + 2)); assertTrue(settings.sized);
        wheel(controls, button(buttons, 116), -1); assertEquals(1440, settings.size); assertEquals(125, settings.scale);
        assertFalse(video.sized);
        wheel(controls, button(buttons, 143), 1); assertEquals(75, video.scale);
        assertTrue(button(buttons, 142).mousePressed(null, 10, button(buttons, 142).yPosition + 2)); assertTrue(video.sized);
        wheel(controls, button(buttons, 143), 1); assertEquals(720, video.size); assertEquals(1440, settings.size);
        // 切り替えを戻すと、前に選んだ倍率に戻ります。
        button(buttons, 141).mousePressed(null, 10, button(buttons, 141).yPosition + 2);
        assertEquals("125%", settings.photoSizeLabel());
    }
    /** Spout出力中は、映像の大きさだけを操作できなくし、理由を出します。画像の大きさと構図は変えられます。 */
    @Test public void videoSizeIsLockedWhileSpoutIsRunning() {
        boolean[] running = {true};
        CameraControls controls = new CameraControls(); controls.action(new GuiButton(301, 0, 0, "")); controls.videoLocked(() -> running[0]);
        CameraSettings settings = new CameraSettings(); CameraVideo video = new CameraVideo();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        controls.build(buttons, settings, new CameraNavigation(), video, 8, 88, 208, 224, () -> {});
        GuiButton toggle = button(buttons, 142); CameraDropdown list = (CameraDropdown) button(buttons, 143);
        assertFalse(toggle.enabled); assertFalse(list.enabled);
        assertFalse(toggle.mousePressed(null, toggle.xPosition + 2, toggle.yPosition + 2)); assertFalse(list.mousePressed(null, list.xPosition + 2, list.yPosition + 2));
        assertFalse(controls.wheel(toggle.xPosition + 2, toggle.yPosition + 2, 1)); assertFalse(controls.wheel(list.xPosition + 2, list.yPosition + 2, 1));
        assertFalse(video.sized); assertEquals(100, video.scale);
        assertTrue(button(buttons, 141).enabled); wheel(controls, button(buttons, 116), -1); assertEquals(125, settings.scale);
        assertEquals("構図", controls.headingLabels().get(0));
        assertTrue(controls.headingNotes(0)[0].contains("映像の大きさも変わります")); assertTrue(controls.headingNotes(1)[0].contains("変更不可"));
        // 出力を止めると、パネルを開いたままでも操作できます。
        running[0] = false; controls.updateVideoLock();
        assertEquals(0, controls.headingNotes(0).length); assertEquals(0, controls.headingNotes(1).length);
        wheel(controls, list, -1); assertEquals(125, video.scale);
        // リストを開いている間に出力が始まったら、リストを閉じます。
        controls.action(list); assertTrue(list.expanded());
        running[0] = true; controls.updateVideoLock(); assertFalse(list.expanded()); assertFalse(list.enabled);
    }
    private static void wheel(CameraControls controls, GuiButton button, int direction) {
        assertTrue(controls.wheel(button.xPosition + 2, button.yPosition + 2, direction));
    }
    private static GuiButton button(List<GuiButton> buttons, int id) { return buttons.stream().filter(button -> button.id == id).findFirst().get(); }
}
