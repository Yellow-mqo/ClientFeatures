package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

// ギャラリーの一覧の読み取り、PNGの埋め込み情報の読み取り、画像の縮小読み込み、入口のボタンの位置を確かめます。
public class CameraGalleryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static Path file(Path path, long modified) throws IOException {
        Files.createDirectories(path.getParent());
        Files.write(path, new byte[] {1, 2, 3});
        Files.setLastModifiedTime(path, FileTime.fromMillis(modified));
        return path;
    }

    private static List<String> names(List<CameraGalleryItems.Item> items) {
        List<String> names = new ArrayList<String>();
        for (CameraGalleryItems.Item item : items) names.add(item.name());
        return names;
    }

    // 標準のスクリーンショットと、PNGを含まないフォルダー・PNG以外のファイルは並べず、新しい順に並べます。
    // 連写のフォルダーは1つのまとまりにし、中は撮影順(名前順)に並べます。
    @Test public void listsPhotosAndSeriesNewestFirstWithoutVanillaScreenshots() throws IOException {
        Path root = temporary.newFolder("screenshots").toPath();
        file(root.resolve("camera_2026-12-12_05.30.00.000.png"), 1_000_000L);
        file(root.resolve("camera_2026-12-13_10.00.00.000.png"), 3_000_000L);
        file(root.resolve("2026-12-14_08.00.00.png"), 9_000_000L);
        file(root.resolve("2026-12-14_08.00.00_2.png"), 9_000_000L);
        file(root.resolve("memo.txt"), 9_000_000L);
        file(root.resolve(".camera-123.tmp"), 9_000_000L);
        Path series = root.resolve("camera_2026-12-12_06.00.00.000");
        file(series.resolve("camera_2026-12-12_06.00.00.000_002.png"), 2_000_000L);
        file(series.resolve("camera_2026-12-12_06.00.00.000_001.png"), 2_100_000L);
        file(series.resolve("camera_2026-12-12_06.00.00.000_010.png"), 1_900_000L);
        Files.createDirectories(root.resolve("empty"));
        file(root.resolve("notes").resolve("a.txt"), 9_000_000L);

        List<CameraGalleryItems.Item> items = CameraGalleryItems.scan(root);
        assertEquals(Arrays.asList("camera_2026-12-13_10.00.00.000.png", "camera_2026-12-12_06.00.00.000", "camera_2026-12-12_05.30.00.000.png"), names(items));
        CameraGalleryItems.Item group = items.get(1);
        assertTrue(group.group());
        assertEquals(2_100_000L, group.modified);
        assertEquals(3, group.photos.size());
        assertEquals("camera_2026-12-12_06.00.00.000_001.png", group.cover().name());
        assertEquals("camera_2026-12-12_06.00.00.000_010.png", group.photos.get(2).name());
        assertFalse(items.get(0).group());
        assertEquals(3, items.get(0).cover().size);
    }

    // 連写全体のフォルダー(burst)の中は、連写ごとのまとまりとして並べます。保存先の直下にある連写も一緒に並べます。
    // それ以外のフォルダーの中のフォルダーは読みません。
    @Test public void listsEachBurstInsideTheBurstFolder() throws IOException {
        Path root = temporary.newFolder("screenshots").toPath();
        file(root.resolve("burst").resolve("camera_b").resolve("camera_b_001.png"), 4_000_000L);
        file(root.resolve("burst").resolve("camera_a").resolve("camera_a_001.png"), 2_000_000L);
        file(root.resolve("burst").resolve("camera_a").resolve("camera_a_002.png"), 2_000_000L);
        file(root.resolve("burst").resolve(".hidden").resolve("x.png"), 9_000_000L);
        Files.createDirectories(root.resolve("burst").resolve("empty"));
        file(root.resolve("camera_old").resolve("camera_old_001.png"), 3_000_000L);
        file(root.resolve("other").resolve("deep").resolve("x.png"), 9_000_000L);
        file(root.resolve("camera_single.png"), 1_000_000L);
        List<CameraGalleryItems.Item> items = CameraGalleryItems.scan(root);
        assertEquals(Arrays.asList("camera_b", "camera_old", "camera_a", "camera_single.png"), names(items));
        assertTrue(items.get(0).group());
        assertEquals(2, items.get(2).photos.size());
    }

    @Test public void missingDestinationIsEmpty() throws IOException {
        assertTrue(CameraGalleryItems.scan(temporary.getRoot().toPath().resolve("missing")).isEmpty());
    }

    @Test public void recognizesVanillaScreenshotNames() {
        assertTrue(CameraGalleryItems.isVanillaScreenshot("2026-12-14_08.00.00.png"));
        assertTrue(CameraGalleryItems.isVanillaScreenshot("2026-12-14_08.00.00_12.png"));
        assertFalse(CameraGalleryItems.isVanillaScreenshot("camera_2026-12-14_08.00.00.000.png"));
        assertFalse(CameraGalleryItems.isVanillaScreenshot("2026-12-14_08.00.00.000.png"));
    }

    private static byte[] cameraPng(boolean embed) throws IOException {
        CameraSettings settings = new CameraSettings();
        settings.fov = 40; settings.exposure = 50;
        CameraGeometry geometry = new CameraGeometry(64, 36, settings, 16384);
        try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            int[] pixels = new int[raster.width * raster.height];
            Arrays.fill(pixels, 0x336699);
            raster.tile(0, 0, raster.width, raster.height, pixels, raster.width);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            CameraPng.write(out, raster, geometry, settings, null, 1, embed);
            return out.toByteArray();
        }
    }

    // 埋め込みの撮影設定の要約と画素数を、画像データより前だけ読んで取り出します。
    @Test public void readsEmbeddedSettingsAndSize() throws IOException {
        byte[] png = cameraPng(true);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        CameraPngInfo info = CameraPngInfo.read(new ByteArrayInputStream(png));
        assertEquals(image.getWidth(), info.width);
        assertEquals(image.getHeight(), info.height);
        assertTrue(info.embedded());
        assertTrue(info.summary(), info.summary().contains("画角: 40.0度"));
        assertTrue(info.summary(), info.summary().contains("露出: +0.5 EV"));
        // 画像データ以降を読まないため、末尾が欠けていても読めます。
        CameraPngInfo truncated = CameraPngInfo.read(new ByteArrayInputStream(Arrays.copyOf(png, png.length - 20)));
        assertEquals(info.summary(), truncated.summary());
    }

    @Test public void photosWithoutEmbeddedSettingsHaveNoSummary() throws IOException {
        byte[] png = cameraPng(false);
        CameraPngInfo info = CameraPngInfo.read(new ByteArrayInputStream(png));
        assertFalse(info.embedded());
        assertNull(info.summary());
        assertTrue(info.width > 0 && info.height > 0);
    }

    @Test(expected = IOException.class) public void rejectsFilesThatAreNotPng() throws IOException {
        CameraPngInfo.read(new ByteArrayInputStream("not a png file".getBytes("UTF-8")));
    }

    @Test public void fitsInsideTheBoxWithoutEnlarging() {
        assertArrayEquals(new int[] {384, 216}, CameraGalleryImages.fit(3840, 2160, 384, 216));
        assertArrayEquals(new int[] {122, 216}, CameraGalleryImages.fit(1080, 1920, 384, 216));
        assertArrayEquals(new int[] {100, 50}, CameraGalleryImages.fit(100, 50, 384, 216));
        // 枠の2倍を下回らない範囲で間引きます。
        assertEquals(10, CameraGalleryImages.subsampling(7680, 4320, 384, 216));
        assertEquals(1, CameraGalleryImages.subsampling(500, 300, 384, 216));
    }

    // 大きな写真を枠に収まる大きさで読み、縦横比と色を保ちます。
    @Test public void decodesLargePhotosIntoTheBox() throws IOException {
        BufferedImage image = new BufferedImage(1600, 900, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 900; y++) for (int x = 0; x < 1600; x++) image.setRGB(x, y, x < 800 ? 0xFF0000 : 0x0000FF);
        Path path = temporary.newFile("large.png").toPath();
        ImageIO.write(image, "png", path.toFile());
        CameraGalleryImages.Decoded decoded = CameraGalleryImages.decode(path, 160, 160);
        assertEquals(160, decoded.width);
        assertEquals(90, decoded.height);
        assertEquals(1600, decoded.sourceWidth);
        assertEquals(900, decoded.sourceHeight);
        assertEquals(0xFFFF0000, decoded.pixels[45 * 160 + 20]);
        assertEquals(0xFF0000FF, decoded.pixels[45 * 160 + 140]);
    }

    @Test(expected = IOException.class) public void brokenImagesFailWithIOException() throws IOException {
        Path path = temporary.newFile("broken.png").toPath();
        Files.write(path, new byte[] {1, 2, 3, 4});
        CameraGalleryImages.decode(path, 160, 90);
    }

    private static int[] rect(int x, int y, int width, int height) { return new int[] {x, y, width, height}; }

    // 標準のタイトル画面(427 x 240)では「設定」「終了」の段の右外に、言語ボタンと左右対称に置きます。
    @Test public void placesTheIconRightOfTheTitleScreenRow() {
        int center = 213, j = 240 / 4 + 48;
        List<int[]> buttons = Arrays.asList(rect(center - 100, j, 200, 20), rect(center - 100, j + 24, 200, 20),
            rect(center - 100, j + 48, 98, 20), rect(center + 2, j + 48, 98, 20),
            rect(center - 100, j + 84, 98, 20), rect(center + 2, j + 84, 98, 20), rect(center - 124, j + 84, 20, 20));
        int[] quit = buttons.get(5);
        assertArrayEquals(new int[] {center + 104, j + 84}, CameraGalleryEntry.place(buttons, quit, 427, 240));
    }

    // 他のMODが段の右外にボタンを足していれば、その外側に置きます。画面からはみ出すなら段の左外へ、それも塞がっていれば右上の隅へ置きます。
    @Test public void avoidsButtonsAddedByOtherMods() {
        List<int[]> row = new ArrayList<int[]>(Arrays.asList(rect(100, 100, 98, 20), rect(202, 100, 98, 20), rect(304, 100, 20, 20)));
        assertArrayEquals(new int[] {328, 100}, CameraGalleryEntry.place(row, row.get(0), 427, 240));
        assertArrayEquals(new int[] {76, 100}, CameraGalleryEntry.place(row, row.get(0), 340, 240));
        row.add(rect(0, 100, 90, 20));
        assertArrayEquals(new int[] {316, 4}, CameraGalleryEntry.place(row, row.get(0), 340, 240));
    }

    // 写真の縦横比を保ったまま、最後の段のほかは左右いっぱいに揃え、写真の間に指定の隙間だけを空けます。
    @Test public void packsRowsToTheFullWidthWithoutChangingTheAspect() {
        double[] aspects = {1.5, 1.5, 0.5625, 2.35, 1, 1.7778, 1.5, 0.8, 1.5, 1.5, 1.5, 1.5, 1.5, 1.5, 1.5, 0.6667, 1.5};
        for (int width : new int[] {304, 411, 624}) for (int target : new int[] {32, 84, 200}) {
            CameraGalleryLayout layout = new CameraGalleryLayout(aspects, width, target, 2);
            assertEquals(aspects.length, layout.cells.size());
            int lastRow = layout.cells.get(aspects.length - 1).y;
            for (int i = 0; i < aspects.length; i++) {
                CameraGalleryLayout.Cell cell = layout.cells.get(i);
                String where = width + "/" + target + " " + i;
                assertTrue(where, cell.x >= 0 && cell.x + cell.width <= width);
                // 幅と高さを画素に丸めた分の差だけを許します。
                assertEquals(where, cell.height * aspects[i], cell.width, 1.5 + aspects[i]);
                CameraGalleryLayout.Cell next = i + 1 < aspects.length ? layout.cells.get(i + 1) : null;
                if (next != null && next.y == cell.y) assertEquals(where, cell.x + cell.width + 2, next.x);
                else if (next != null) {
                    assertEquals(where, cell.y + cell.height + 2, next.y);
                    assertEquals(where, width, cell.x + cell.width);
                }
                assertEquals(where, i, layout.at(cell.x + cell.width - 1, cell.y + cell.height - 1));
                if (cell.y == lastRow) assertTrue(where, cell.height <= target);
            }
            assertEquals(-1, layout.at(0, layout.height));
        }
        assertEquals(0, new CameraGalleryLayout(new double[0], 300, 84, 2).height);
    }

    // カーソルの位置に見えている所を動かさずに拡大し、縮小し切ると全体表示に戻り、写真の端は枠の内側へ入りません。
    @Test public void zoomKeepsThePointUnderTheCursor() {
        CameraGalleryZoom zoom = new CameraGalleryZoom();
        zoom.wheel(3, 60, -30);
        assertEquals(60 / 1.0, (60 - zoom.x) / zoom.scale, 1e-9);
        assertEquals(-30 / 1.0, (-30 - zoom.y) / zoom.scale, 1e-9);
        zoom.x = 10000;
        zoom.clamp(300, 200, 400, 200);
        assertEquals((300 * zoom.scale - 400) / 2, zoom.x, 1e-9);
        zoom.wheel(100, 0, 0);
        assertEquals(CameraGalleryZoom.LIMIT, zoom.scale, 0);
        zoom.wheel(-100, 50, 50);
        assertFalse(zoom.zoomed());
        assertEquals(0, zoom.x, 0);
        assertEquals(0, zoom.y, 0);
    }

    @Test public void readsTheAspectFromThePngHeader() throws IOException {
        Path photo = temporary.newFile("photo.png").toPath(), broken = temporary.newFile("broken2.png").toPath();
        ImageIO.write(new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB), "png", photo.toFile());
        assertEquals(1.5, new CameraGalleryItems.Photo(photo, 0, 0).aspect(), 1e-9);
        assertEquals(16 / 9.0, new CameraGalleryItems.Photo(broken, 0, 0).aspect(), 1e-9);
    }

    // アイコンは枠の端で切れず、左右のくの字は互いに鏡像です。
    @Test public void iconsFitInsideTheirBox() {
        for (int size : new int[] {12, 14, 24, 42}) {
            for (CameraGalleryIcons.Icon icon : CameraGalleryIcons.Icon.values()) {
                int[] pixels = CameraGalleryIcons.paint(icon, size);
                int drawn = 0;
                for (int i = 0; i < pixels.length; i++) {
                    int alpha = pixels[i] >>> 24, x = i % size, y = i / size;
                    if (alpha > 128) drawn++;
                    if (x == 0 || y == 0 || x == size - 1 || y == size - 1) assertTrue(icon + " " + size, alpha < 160);
                }
                assertTrue(icon + " " + size, drawn > size / 2);
            }
            int[] left = CameraGalleryIcons.paint(CameraGalleryIcons.Icon.PREVIOUS, size), right = CameraGalleryIcons.paint(CameraGalleryIcons.Icon.NEXT, size);
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++)
                assertEquals(left[y * size + x] >>> 24, right[y * size + size - 1 - x] >>> 24, 40);
        }
    }

    @Test public void formatsFileSizes() {
        assertEquals("512 B", CameraGalleryScreen.size(512));
        assertEquals("1.5 KB", CameraGalleryScreen.size(1536));
        assertEquals("2.0 MB", CameraGalleryScreen.size(2L * 1024 * 1024));
    }
}
