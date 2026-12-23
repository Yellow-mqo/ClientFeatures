package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.settings.GameSettings;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CameraTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void presetsRemainIndependentAndStorageIsSharedAcrossLoads() throws Exception {
        File file = new File(temporary.getRoot(), "features.properties"); UnifiedConfig.initialize(file);
        CameraProfiles p = CameraConfig.snapshot(); p.current.fov = 42; p.storage.folder = "鉄道/撮影";
        int first = p.create("鉄道", p.current), copy = p.duplicate(first);
        p.presets.get(copy).name = "鉄道・夜"; p.presets.get(copy).settings.exposure = 200;
        assertEquals(0, p.presets.get(first).settings.exposure);
        p.apply(copy); p.current.fov = 30; assertEquals(42, p.presets.get(copy).settings.fov, 0);
        assertEquals("鉄道/撮影", p.storage.folder); p.delete(first); CameraConfig.save(p); UnifiedConfig.initialize(file);
        CameraProfiles loaded = CameraConfig.snapshot(); assertEquals(2, loaded.presets.size());
        assertEquals("鉄道・夜", loaded.presets.get(1).name); assertEquals(200, loaded.presets.get(1).settings.exposure);
        assertEquals(30, loaded.current.fov, 0); assertEquals("鉄道/撮影", loaded.storage.folder);
    }
    @Test public void deletingEveryPresetKeepsCurrentSettingsAndCanBeSaved() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties")); CameraProfiles p = CameraConfig.snapshot();
        p.current.fov = 32; p.delete(0); CameraConfig.save(p);
        assertTrue(CameraConfig.snapshot().presets.isEmpty()); assertEquals(32, CameraConfig.snapshot().current.fov, 0);
        assertEquals(0, CameraConfig.snapshot().create("新規", p.current));
    }
    @Test public void duplicateNamesAreUniqueAndThePresetLimitIsEnforced() {
        CameraProfiles p = new CameraProfiles(); int a = p.create("標準", p.current), b = p.create("標準", p.current);
        assertNotEquals(p.presets.get(a).name, p.presets.get(b).name);
        while (p.presets.size() < CameraProfiles.LIMIT) p.create("撮影", p.current);
        try { p.duplicate(0); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(CameraProfiles.LIMIT, p.presets.size());
    }
    @Test public void commonTransactionCancelsAndCommitsProfilesStorageAndEnableState() throws Exception {
        File file = new File(temporary.getRoot(), "features.properties"); UnifiedConfig.initialize(file); CameraConfig.setEnabled(true);
        byte[] before = Files.readAllBytes(file.toPath()); UnifiedConfig.beginEditing();
        CameraProfiles p = CameraConfig.snapshot(); p.create("未保存", p.current); p.storage.folder = "new";
        CameraConfig.save(p); CameraConfig.setEnabled(false); assertFalse(CameraConfig.enabled());
        assertArrayEquals(before, Files.readAllBytes(file.toPath())); UnifiedConfig.cancelEditing();
        assertTrue(CameraConfig.enabled()); assertEquals(1, CameraConfig.snapshot().presets.size()); assertEquals("", CameraConfig.snapshot().storage.folder);
        UnifiedConfig.beginEditing(); CameraConfig.save(p); UnifiedConfig.commitEditing(); UnifiedConfig.initialize(file);
        assertEquals(2, CameraConfig.snapshot().presets.size()); assertEquals("new", CameraConfig.snapshot().storage.folder);
    }
    @Test public void legacyStorageMigratesAndRemovedOptionsAreNotWrittenBack() {
        Properties p = new Properties(); p.setProperty("camera.current.folder", "鉄道"); p.setProperty("camera.current.prefix", "撮影");
        for (String key : new String[] {"brightness", "jpeg", "quality", "timer", "perspective", "grid", "hideHud", "hideHand", "bobbing", "notify", "closeAfterShot"})
            p.setProperty("camera.current." + key, "true");
        CameraProfiles profiles = CameraProfiles.read(p); assertEquals("鉄道", profiles.storage.folder); assertEquals("撮影", profiles.storage.prefix);
        Properties saved = profiles.properties(); assertEquals("鉄道", saved.getProperty("camera.storage.folder"));
        assertFalse(saved.containsKey("camera.current.folder")); assertFalse(saved.containsKey("camera.current.jpeg"));
        assertEquals(0, profiles.current.exposure);
    }
    @Test public void invalidLoadedNumbersAndChoicesAreCorrected() {
        Properties p = new Properties(); p.setProperty("fov", "900"); p.setProperty("exposure", "-999");
        p.setProperty("scale", "41"); p.setProperty("aspect", "99");
        CameraSettings s = CameraSettings.read(p, ""); assertEquals(CameraSettings.MAX_FOV, s.fov, 0); assertEquals(-400, s.exposure);
        assertEquals(100, s.scale); assertEquals(CameraSettings.ASPECTS.length - 1, s.aspect);
        p.setProperty("fov", "NaN"); assertTrue(Double.isFinite(CameraSettings.read(p, "").fov));
    }
    @Test public void lensMillimetresAndFieldOfViewRoundTripWithoutRoundingDrift() {
        CameraWideLensConfig.use(true);
        CameraSettings s = new CameraSettings();
        for (double fov : new double[] {0.5, 1, 5, 15, 42.5, 70, 119, 120, 150, 170}) {
            s.fov = fov; double focal = s.focalLength(); s.focalLength(focal); assertEquals(fov, s.fov, 1e-10);
        }
        s.focalLength(50); assertEquals(26.99146656, s.fov, 0.00001);
        Properties p = new Properties(); s.write(p, ""); assertEquals(50, CameraSettings.read(p, "").focalLength(), 1e-9);
    }
    @Test public void invalidDestinationsAndReservedWindowsNamesAreRejected() {
        for (String folder : new String[] {"../outside", "C:/outside", "/outside", "one/../../outside", "one\\two", "NUL", "NUL.txt", "folder.", "one/./two"}) {
            CameraStorage s = new CameraStorage(); s.folder = folder;
            try { CameraSettings.directory(temporary.getRoot().toPath(), s); fail(folder); } catch (IllegalArgumentException expected) { }
        }
        for (String prefix : new String[] {"", "../outside", "a/b", "a:b", "CON", "name?", "name "}) {
            CameraStorage s = new CameraStorage(); s.prefix = prefix;
            try { s.validate(); fail(prefix); } catch (IllegalArgumentException expected) { }
        }
        CameraStorage s = new CameraStorage(); s.folder = "鉄道/旅行"; s.prefix = "撮影"; s.validate();
        assertTrue(CameraSettings.directory(temporary.getRoot().toPath(), s).endsWith("screenshots/鉄道/旅行"));
    }
    @Test public void failedValidationDoesNotOverwritePersistedSettings() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties")); CameraConfig.save(CameraConfig.snapshot());
        Properties before = UnifiedConfig.snapshot(); CameraProfiles p = CameraConfig.snapshot(); p.storage.folder = "../outside";
        try { CameraConfig.save(p); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(before, UnifiedConfig.snapshot());
    }
    @Test public void allAspectRatiosAndRotationsStayWithinSmallAndOddFrames() {
        CameraSettings s = new CameraSettings(); s.aspect = 3; assertArrayEquals(new int[] {420, 0, 1080, 1080}, s.crop(1920, 1080));
        s.aspect = 1; s.flipped = true; assertEquals("9:16", s.aspectLabel()); assertEquals(9.0 / 16, s.ratio(1920, 1080), 0);
        for (int width : new int[] {1, 3, 853, 1920}) for (int height : new int[] {1, 5, 480, 1080})
            for (int aspect = 0; aspect < CameraSettings.ASPECTS.length; aspect++) for (boolean flip : new boolean[] {false, true}) {
                s.aspect = aspect; s.flipped = flip; int[] c = s.crop(width, height);
                assertTrue(c[0] >= 0 && c[1] >= 0 && c[2] > 0 && c[3] > 0); assertTrue(c[0] + c[2] <= width && c[1] + c[3] <= height);
            }
    }
    @Test public void enlargedCaptureRequestsAnActuallyLargerRenderTarget() {
        CameraSettings s = new CameraSettings(); s.scale = 200;
        CameraGeometry g = new CameraGeometry(1920, 1080, s, 8192);
        assertEquals(3840, g.renderWidth); assertEquals(2160, g.renderHeight); assertEquals(3840, g.outputWidth); assertEquals(2160, g.outputHeight);
        s.scale = 400; g = new CameraGeometry(854, 480, s, 8192); assertEquals(3416, g.renderWidth); assertEquals(1920, g.renderHeight);
        s.scale = 50; g = new CameraGeometry(1920, 1080, s, 8192); assertEquals(1920, g.renderWidth); assertEquals(960, g.outputWidth);
    }
    @Test public void largeImagesWarnWithoutReducingOrRejectingTheRequestedSize() {
        CameraSettings s = new CameraSettings(); s.scale = 400;
        CameraGeometry large = new CameraGeometry(3840, 2160, s, 8192);
        assertEquals(15360, large.outputWidth); assertEquals(8640, large.outputHeight); assertTrue(large.exceedsRecommended(8192));
        large = new CameraGeometry(1920, 1080, s, 4096); assertTrue(large.exceedsRecommended(4096)); assertEquals(7680, large.renderWidth);
    }
    @Test public void blackBarsKeepContentPixelsAndProduceASixteenByNineCanvas() {
        CameraSettings s = new CameraSettings(); s.aspect = 5; s.barMode = 1;
        CameraGeometry g = new CameraGeometry(160, 90, s, 8192);
        assertEquals(45, g.contentWidth); assertEquals(90, g.contentHeight); assertEquals(160, g.outputWidth); assertEquals(90, g.outputHeight);
        int[] pixels = new int[160 * 90]; Arrays.fill(pixels, 0x804020);
        BufferedImage image = CameraImages.prepare(pixels, 160, g, s);
        assertEquals(0, image.getRGB(0, 40) & 0xFFFFFF); assertEquals(0x804020, image.getRGB(80, 40) & 0xFFFFFF);
        s.barMode = 0; g = new CameraGeometry(160, 90, s, 8192); assertEquals(45, g.outputWidth);
        s.barMode = 1;
        for (int aspect = 0; aspect < CameraSettings.ASPECTS.length; aspect++) for (boolean flip : new boolean[] {false, true}) {
            s.aspect = aspect; s.flipped = flip; g = new CameraGeometry(853, 481, s, 8192);
            assertEquals(g.outputWidth * 9, g.outputHeight * 16); assertTrue(g.contentWidth <= g.outputWidth && g.contentHeight <= g.outputHeight);
        }
    }
    @Test public void bottomUpPixelsAreFlippedAndTexturePaddingIsExcluded() {
        int[] pixels = {0xFF0000, 0xFF0000, 0, 0, 0x0000FF, 0x00FF00, 0, 0, 0, 0, 0, 0};
        CameraSettings s = new CameraSettings(); CameraGeometry g = new CameraGeometry(2, 2, s, 8192);
        BufferedImage image = CameraImages.prepare(pixels, 4, g, s);
        assertEquals(0x0000FF, image.getRGB(0, 0) & 0xFFFFFF); assertEquals(0x00FF00, image.getRGB(1, 0) & 0xFFFFFF);
        assertEquals(0xFF0000, image.getRGB(0, 1) & 0xFFFFFF);
    }
    @Test public void positiveExposureBrightensShadowsAndPreservesHighlightColors() {
        CameraSettings s = new CameraSettings(); s.exposure = 100; CameraGeometry g = new CameraGeometry(2, 1, s, 8192);
        BufferedImage image = CameraImages.prepare(new int[] {0x402010, 0xC09080}, 2, g, s);
        assertEquals(0x6F371C, image.getRGB(0, 0) & 0xFFFFFF); assertEquals(0xD8BBB1, image.getRGB(1, 0) & 0xFFFFFF);
        s.exposure = -100; image = CameraImages.prepare(new int[] {0x402010, 0}, 2, g, s); assertEquals(0x201008, image.getRGB(0, 0) & 0xFFFFFF);
    }
    @Test public void highResolutionPixelDetailIsKeptAtItsRenderedSize() {
        CameraSettings s = new CameraSettings(); s.scale = 200; CameraGeometry g = new CameraGeometry(4, 2, s, 8192);
        int[] pixels = new int[g.renderWidth * g.renderHeight];
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 2 == 0 ? 0xFFFFFF : 0;
        BufferedImage image = CameraImages.prepare(pixels, g.renderWidth, g, s); assertEquals(8, image.getWidth()); assertEquals(4, image.getHeight());
        assertEquals(0xFFFFFF, image.getRGB(0, 0) & 0xFFFFFF); assertEquals(0, image.getRGB(1, 0) & 0xFFFFFF);
    }
    @Test public void pngWritesToSelectedFolderWithoutOverwritingExistingFiles() throws Exception {
        CameraStorage s = new CameraStorage(); s.folder = "camera/test"; s.prefix = "試験";
        Path first = CameraImages.save(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), temporary.getRoot().toPath(), s);
        byte[] original = Files.readAllBytes(first); Path second = CameraImages.save(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), temporary.getRoot().toPath(), s);
        assertNotEquals(first, second); assertArrayEquals(original, Files.readAllBytes(first)); assertEquals(8, ImageIO.read(first.toFile()).getWidth());
        assertTrue(first.toString().endsWith(".png")); try (java.util.stream.Stream<Path> files = Files.list(first.getParent())) { assertEquals(2, files.count()); }
    }
    @Test public void previewUsesFirstPersonAndNeverChangesMinecraftGamma() {
        GameSettings game = new GameSettings(); game.fovSetting = 92; game.gammaSetting = 0.2F;
        game.thirdPersonView = 2; game.viewBobbing = true; game.hideGUI = false;
        CameraView view = new CameraView(game); CameraSettings camera = new CameraSettings(); camera.fov = 24; camera.exposure = 200;
        view.apply(game, camera); assertEquals(24, game.fovSetting, 0); assertEquals(0.2F, game.gammaSetting, 0);
        assertTrue(game.hideGUI); assertEquals(0, game.thirdPersonView); assertFalse(game.viewBobbing); view.restore(game);
        assertEquals(92, game.fovSetting, 0); assertEquals(2, game.thirdPersonView); assertFalse(game.hideGUI); assertTrue(game.viewBobbing);
    }
    @Test public void freeCameraMovesAtConstantSpeedAndStopsWithoutInertia() {
        CameraMotion forward = new CameraMotion(), diagonal = new CameraMotion();
        for (int i = 0; i < 20; i++) { forward.move(1, 0, 0, 0.05); diagonal.move(1, 1, 1, 0.05); }
        assertEquals(5, forward.z, 1e-9); assertEquals(5, Math.sqrt(diagonal.x * diagonal.x + diagonal.y * diagonal.y + diagonal.z * diagonal.z), 1e-9);
        double before = forward.z; forward.move(0, 0, 0, 0.05); assertEquals(before, forward.z, 0);
        forward.pitch = -90; forward.move(1, 0, 0, 0.1); assertEquals(0, forward.y, 0);
        forward.move(0, 0, 1, 0.1); assertEquals(0.5, forward.y, 1e-9);
    }
    @Test public void mouseLookRespectsSensitivityInvertAndPitchLimits() {
        CameraMotion motion = new CameraMotion(); motion.look(100, 100, 0.5, false); assertTrue(motion.yaw > 0); assertTrue(motion.pitch < 0);
        motion.look(0, -10000, 0.5, false); assertEquals(90, motion.pitch, 0); motion.look(0, 10000, 0.5, false); assertEquals(-90, motion.pitch, 0);
        motion.pitch = 0; motion.look(0, 100, 0.5, true); assertTrue(motion.pitch > 0);
    }
    @Test public void strafingRightMatchesMinecraftYawAndLeftIsTheOpposite() {
        CameraMotion right = new CameraMotion(); right.move(0, 1, 0, 0.1); assertEquals(-0.5, right.x, 1e-9); assertEquals(0, right.z, 1e-9);
        CameraMotion left = new CameraMotion(); left.move(0, -1, 0, 0.1); assertEquals(0.5, left.x, 1e-9);
        right = new CameraMotion(); right.yaw = 90; right.move(0, 1, 0, 0.1); assertEquals(0, right.x, 1e-9); assertEquals(-0.5, right.z, 1e-9);
    }
    @Test public void cameraAndSettingsKeysDoNotConflictWithVanillaOrEachOther() {
        CameraClient camera = new CameraClient(); GameSettings game = new GameSettings();
        for (net.minecraft.client.settings.KeyBinding key : game.keyBindings) {
            assertNotEquals(key.getKeyDescription(), key.getKeyCode(), camera.openKey().getKeyCode());
            assertNotEquals(key.getKeyDescription(), key.getKeyCode(), camera.settingsKey().getKeyCode());
        }
        assertNotEquals(camera.openKey().getKeyCode(), camera.settingsKey().getKeyCode());
    }
    @Test public void everyNewCameraSessionStartsWithItsPanelHidden() throws Exception {
        java.lang.reflect.Field panel = CameraScreen.class.getDeclaredField("panel"); panel.setAccessible(true);
        CameraScreen first = new CameraScreen(new CameraClient()); assertFalse(panel.getBoolean(first)); panel.setBoolean(first, true);
        assertFalse(panel.getBoolean(new CameraScreen(new CameraClient())));
    }
}

