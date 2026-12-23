package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

// 撮影設定を写真のPNGへ埋め込みます。iTXtとeXIfを画像データの前に置き、画像は変わらず読めること、無効なら従来と同じバイト列になることを確かめます。
public class CameraMetadataTest {
    private static final class Chunk { String type; byte[] data; }

    private static List<Chunk> chunks(byte[] png) {
        ByteBuffer in = ByteBuffer.wrap(png); in.position(8);
        List<Chunk> result = new ArrayList<Chunk>();
        while (in.hasRemaining()) {
            int length = in.getInt(); byte[] type = new byte[4]; in.get(type); byte[] data = new byte[length]; in.get(data);
            CRC32 crc = new CRC32(); crc.update(type); crc.update(data);
            assertEquals((int) crc.getValue(), in.getInt());
            Chunk chunk = new Chunk(); chunk.type = new String(type, StandardCharsets.US_ASCII); chunk.data = data; result.add(chunk);
        }
        return result;
    }
    private static byte[] write(CameraSettings settings, boolean embed) throws Exception {
        CameraGeometry geometry = new CameraGeometry(64, 36, settings, 16384);
        try (CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight)) {
            int[] pixels = new int[raster.width * raster.height];
            for (int i = 0; i < pixels.length; i++) pixels[i] = i * 2654435761L > 0 ? 0x336699 : 0xCC9933;
            raster.tile(0, 0, raster.width, raster.height, pixels, raster.width);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            CameraPng.write(out, raster, geometry, settings, null, 1, embed);
            if (!embed) {
                ByteArrayOutputStream plain = new ByteArrayOutputStream();
                CameraPng.write(plain, raster, geometry, settings, null, 1);
                assertArrayEquals(plain.toByteArray(), out.toByteArray());
            }
            return out.toByteArray();
        }
    }
    private static Map<String, String> texts(List<Chunk> chunks) {
        Map<String, String> result = new HashMap<String, String>();
        for (Chunk chunk : chunks) if (chunk.type.equals("iTXt")) {
            int end = 0; while (chunk.data[end] != 0) end++;
            String keyword = new String(chunk.data, 0, end, StandardCharsets.ISO_8859_1);
            assertEquals(0, chunk.data[end + 1]); // 圧縮なし
            int language = end + 3; while (chunk.data[language] != 0) language++;
            int translated = language + 1; while (chunk.data[translated] != 0) translated++;
            result.put(keyword, new String(chunk.data, translated + 1, chunk.data.length - translated - 1, StandardCharsets.UTF_8));
        }
        return result;
    }
    /** TIFFのIFDを読み、タグごとの値(4バイトに収まらない値は位置の先)を返します。 */
    private static Map<Integer, byte[]> ifd(ByteBuffer tiff, int offset, Map<Integer, byte[]> result) {
        int count = tiff.getShort(offset) & 0xFFFF;
        for (int i = 0; i < count; i++) {
            int at = offset + 2 + i * 12, tag = tiff.getShort(at) & 0xFFFF, type = tiff.getShort(at + 2), n = tiff.getInt(at + 4);
            int size = n * (type == 3 ? 2 : type == 4 ? 4 : type == 5 || type == 10 ? 8 : 1);
            int from = size <= 4 ? at + 8 : tiff.getInt(at + 8);
            byte[] value = new byte[size]; for (int b = 0; b < size; b++) value[b] = tiff.get(from + b);
            result.put(tag, value);
        }
        return result;
    }

    @Test public void embeddedSettingsComeBeforeTheImageAndKeepThePictureReadable() throws Exception {
        CameraSettings settings = new CameraSettings();
        settings.fov = 40; settings.exposure = 50; settings.shutter = true; settings.shutterSpeed = 7; settings.depthOfField = true;
        byte[] png = write(settings, true);
        List<Chunk> chunks = chunks(png);
        int firstData = -1, exif = -1;
        for (int i = 0; i < chunks.size(); i++) {
            if (chunks.get(i).type.equals("IDAT") && firstData < 0) firstData = i;
            if (chunks.get(i).type.equals("eXIf")) exif = i;
        }
        assertTrue(exif > 0 && exif < firstData);
        for (int i = firstData; i < chunks.size(); i++) assertNotEquals("iTXt", chunks.get(i).type);
        assertNotNull(ImageIO.read(new ByteArrayInputStream(png)));

        Map<String, String> texts = texts(chunks);
        assertEquals(CameraMetadata.software(), texts.get("Software"));
        assertTrue(texts.get("Comment").contains("画角: 40.0度"));
        assertTrue(texts.get("Comment").contains("露出: +0.5 EV"));
        assertTrue(texts.get("Comment").contains("シャッター 1/60 秒"));
        // 保存形式の文は、撮影設定として読み戻すと同じ値になります。
        Properties p = new Properties(); p.load(new java.io.StringReader(texts.get(CameraMetadata.SETTINGS_KEYWORD)));
        CameraSettings restored = CameraSettings.read(p, "");
        assertEquals(40, restored.fov, 0); assertEquals(50, restored.exposure); assertTrue(restored.shutter); assertTrue(restored.depthOfField);

        Chunk exifChunk = chunks.get(exif);
        ByteBuffer tiff = ByteBuffer.wrap(exifChunk.data);
        assertEquals('M', tiff.get(0)); assertEquals('M', tiff.get(1)); assertEquals(42, tiff.getShort(2));
        Map<Integer, byte[]> root = ifd(tiff, tiff.getInt(4), new HashMap<Integer, byte[]>());
        assertEquals(CameraMetadata.software() + "\0", new String(root.get(0x0131), StandardCharsets.US_ASCII));
        Map<Integer, byte[]> photo = ifd(tiff, ByteBuffer.wrap(root.get(0x8769)).getInt(), new HashMap<Integer, byte[]>());
        ByteBuffer time = ByteBuffer.wrap(photo.get(0x829A)); assertEquals(1, time.getInt()); assertEquals(60, time.getInt());
        ByteBuffer bias = ByteBuffer.wrap(photo.get(0x9204)); assertEquals(50, bias.getInt()); assertEquals(100, bias.getInt());
        ByteBuffer focal = ByteBuffer.wrap(photo.get(0x920A));
        assertEquals(settings.focalLength(), focal.getInt() / (double) focal.getInt(), 0.01);
        assertEquals(Math.round(settings.focalLength()), ByteBuffer.wrap(photo.get(0xA405)).getShort());
        assertEquals("0232", new String(photo.get(0x9000), StandardCharsets.US_ASCII));
        assertEquals(64, ByteBuffer.wrap(photo.get(0xA002)).getInt());
    }
    @Test public void nothingIsEmbeddedWhenTheSettingIsOff() throws Exception {
        for (Chunk chunk : chunks(write(new CameraSettings(), false))) {
            assertNotEquals("iTXt", chunk.type); assertNotEquals("eXIf", chunk.type);
        }
        // シャッターブレを使わないときは、シャッタースピードを書きません。
        CameraSettings plain = new CameraSettings(); plain.exposure = -40;
        ByteBuffer tiff = ByteBuffer.wrap(CameraMetadata.exif(plain, 10, 10));
        Map<Integer, byte[]> root = ifd(tiff, tiff.getInt(4), new HashMap<Integer, byte[]>());
        Map<Integer, byte[]> photo = ifd(tiff, ByteBuffer.wrap(root.get(0x8769)).getInt(), new HashMap<Integer, byte[]>());
        assertFalse(photo.containsKey(0x829A));
        ByteBuffer bias = ByteBuffer.wrap(photo.get(0x9204)); assertEquals(-40, bias.getInt());
    }
    @Test public void embeddingIsOffByDefaultAndSavedWithTheStorageSettings() {
        assertFalse(new CameraStorage().embedSettings);
        CameraStorage storage = new CameraStorage(); storage.embedSettings = true;
        Properties p = new Properties(); storage.write(p);
        assertTrue(CameraStorage.read(p).embedSettings); assertTrue(storage.copy().embedSettings);
        assertFalse(CameraStorage.read(new Properties()).embedSettings);
    }
}
