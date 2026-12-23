package jp.yellowmqo.clientfeatures.skin;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SkinCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void removedSkinCannotLeaveOldCachedImageVisibleIndefinitely() {
        long start = 100;
        assertTrue(SkinCache.fallbackAllowed(start, start));
        assertTrue(SkinCache.fallbackAllowed(start, start + TimeUnit.SECONDS.toNanos(15)));
        assertFalse(SkinCache.fallbackAllowed(start, start + TimeUnit.SECONDS.toNanos(15) + 1));
    }

    @Test public void explicitlyChangingToDefaultArtworkIsStillANewSkin() {
        java.nio.ByteBuffer placeholder = java.nio.ByteBuffer.wrap(new byte[] {1, 2, 3});
        java.nio.ByteBuffer downloaded = java.nio.ByteBuffer.wrap(new byte[] {1, 2, 3});
        assertEquals(placeholder, downloaded);
        assertTrue(SkinPortDefaults.containsIdentity(java.util.Collections.singleton(placeholder), placeholder));
        assertFalse(SkinPortDefaults.containsIdentity(java.util.Collections.singleton(placeholder), downloaded));
    }

    @Test public void loadingLegacyTextureCannotUseModernModel() {
        assertFalse(SkinCache.matches(64, 32, 64, 64));
        assertTrue(SkinCache.matches(64, 32, 64, 32));
        assertTrue(SkinCache.matches(128, 128, 64, 64));
        assertFalse(SkinCache.matches(0, 0, 64, 64));
    }

    @Test public void cachePreservesTransparencyAndModelTypeTogether() throws Exception {
        File file = new File(folder.getRoot(), "account.skin");
        SkinCache.write(file, SkinCache.decode(png(64, 64, 0x80123456), true));
        SkinCache.Data modern = SkinCache.read(file);
        assertTrue(modern.slim); assertEquals(0x80123456, modern.image.getRGB(0, 0));
        SkinCache.write(file, SkinCache.decode(png(64, 32, 0xFF987654), true));
        SkinCache.Data legacy = SkinCache.read(file);
        assertFalse(legacy.slim); assertEquals(32, legacy.image.getHeight());
        assertEquals(0xFF987654, legacy.image.getRGB(0, 0));
    }

    @Test public void corruptOrOversizedCacheIsRejected() throws Exception {
        File file = new File(folder.getRoot(), "account.skin");
        assertNull(SkinCache.read(file));
        Files.write(file.toPath(), new byte[] {0x43, 0x46, 0x53, 0x31, 1, 0, 0, 0, 5, 1});
        try { SkinCache.read(file); fail(); }
        catch (IOException expected) { /* 途中までの保存ファイルを描画に渡しません。 */ }
        for (byte[] invalid : new byte[][] {new byte[0], new byte[SkinCache.MAX_BYTES + 1], png(64, 48, 0), png(2049, 2049, 0)}) {
            try { SkinCache.decode(invalid, false); fail(); }
            catch (IOException expected) { /* 展開前に寸法と容量を検査します。 */ }
        }
    }

    @Test public void changedSkinAndSlimMetadataReplaceBothMemoryAndDisk() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            File file = new File(folder.getRoot(), "account.skin");
            SkinCache.write(file, SkinCache.decode(png(64, 64, 0xFF112233), false));
            SkinStore store = new SkinStore(worker); store.open(file); drain(worker);
            assertFalse(store.current().slim);
            store.remember(png(64, 64, 0xFF334455), true); drain(worker);
            assertTrue(store.current().slim);
            assertEquals(0xFF334455, store.current().image.getRGB(0, 0));
            assertTrue(SkinCache.read(file).slim);
            store.remember(png(64, 64, 0xFF556677), false); drain(worker);
            assertFalse(store.current().slim);
            assertEquals(0xFF556677, SkinCache.read(file).image.getRGB(0, 0));
            // 壊れた再取得結果は、最後に成功したスキンを消しません。
            store.remember(new byte[] {1}, true); drain(worker);
            assertEquals(0xFF556677, store.current().image.getRGB(0, 0));
        } finally { worker.shutdownNow(); }
    }

    @Test public void latePreviousAccountResultCannotLeakIntoNextAccount() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        CountDownLatch release = new CountDownLatch(1);
        try {
            File first = new File(folder.getRoot(), "first.skin"), second = new File(folder.getRoot(), "second.skin");
            SkinCache.write(second, SkinCache.decode(png(64, 64, 0xFF445566), false));
            SkinStore store = new SkinStore(worker); store.open(first); drain(worker);
            worker.submit(() -> { release.await(); return null; });
            store.remember(png(64, 64, 0xFF112233), true);
            store.open(second);
            assertNull(store.current());
            release.countDown(); drain(worker);
            assertFalse(store.current().slim);
            assertEquals(0xFF445566, store.current().image.getRGB(0, 0));
            assertEquals(0xFF112233, SkinCache.read(first).image.getRGB(0, 0));
            store.open(first); drain(worker);
            assertTrue(store.current().slim);
            assertEquals(0xFF112233, store.current().image.getRGB(0, 0));
        } finally { release.countDown(); worker.shutdownNow(); }
    }

    @Test public void rapidChangesKeepOnlyNewestCompleteSnapshot() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            File file = new File(folder.getRoot(), "account.skin");
            SkinStore store = new SkinStore(worker); store.open(file);
            store.remember(png(64, 64, 0xFF112233), false);
            store.remember(png(64, 64, 0xFF334455), true);
            drain(worker);
            assertTrue(store.current().slim);
            assertEquals(0xFF334455, store.current().image.getRGB(0, 0));
            assertEquals(0xFF334455, SkinCache.read(file).image.getRGB(0, 0));
        } finally { worker.shutdownNow(); }
    }

    private static void drain(ExecutorService worker) throws Exception { worker.submit(() -> {}).get(10, TimeUnit.SECONDS); }
    private static byte[] png(int width, int height, int color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, color);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
