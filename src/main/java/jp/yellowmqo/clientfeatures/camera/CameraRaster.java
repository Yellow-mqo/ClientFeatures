package jp.yellowmqo.clientfeatures.camera;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

// 大きい写真は一時ファイルに分割保存し、全画素をメモリーへ同時に保持しません。
public final class CameraRaster implements Closeable {
    /** 書き出し待ちの分割画像に使ってよいメモリー(KB)です。超えると、空くまで渡す側が待ちます。 */
    static final int PENDING_LIMIT_KB = 256 * 1024;
    private static final Semaphore PENDING = new Semaphore(PENDING_LIMIT_KB);
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "ClientFeatures-Camera-Raster"); thread.setDaemon(true); return thread;
    });
    public final int width, height;
    private final Path file;
    private final FileChannel channel;
    private ByteBuffer buffer = ByteBuffer.allocate(0);
    private final ArrayDeque<Future<?>> writes = new ArrayDeque<>();
    private volatile boolean writing;
    public CameraRaster(int width, int height) throws IOException {
        this.width = width; this.height = height; file = Files.createTempFile("clientfeatures-camera-", ".pixels");
        try { channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE); }
        catch (IOException exception) { Files.deleteIfExists(file); throw exception; }
    }
    private ByteBuffer row(int length) { if (buffer.capacity() < length * 4) buffer = ByteBuffer.allocate(length * 4); buffer.clear(); buffer.limit(length * 4); return buffer; }
    public void tile(int x, int bottom, int w, int h, int[] pixels, int stride) throws IOException {
        if (x < 0 || bottom < 0 || w <= 0 || h <= 0 || x + w > width || bottom + h > height || pixels.length < (h - 1) * stride + w)
            throw new IllegalArgumentException("分割画像の範囲が一致しません");
        for (int y = 0; y < h; y++) {
            ByteBuffer bytes = row(w); bytes.asIntBuffer().put(pixels, y * stride, w);
            long position = ((long) (height - 1 - bottom - y) * width + x) * 4;
            while (bytes.hasRemaining()) channel.write(bytes, position + bytes.position());
        }
    }
    /**
     * 分割画像を別のスレッドで書き出します。渡したpixelsは書き終えるまで使うため、呼び出し側で使い回さないでください。
     * 撮影中にゲームが止まる時間を短くするためのもので、読み込みの前にawaitWritesで書き終えるのを待ちます。
     */
    public synchronized void tileLater(int x, int bottom, int w, int h, int[] pixels) throws IOException {
        if (x < 0 || bottom < 0 || w <= 0 || h <= 0 || x + w > width || bottom + h > height || pixels.length < w * h)
            throw new IllegalArgumentException("分割画像の範囲が一致しません");
        int permits = (int) Math.min(PENDING_LIMIT_KB, ((long) w * h * 4 + 1023) / 1024);
        try { PENDING.acquire(permits); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("撮影画像の一時保存が中断されました"); }
        try {
            writes.add(WRITER.submit(() -> {
                try { tile(x, bottom, w, h, pixels, w); return null; } finally { PENDING.release(permits); }
            }));
            writing = true;
        } catch (RuntimeException exception) { PENDING.release(permits); throw exception; }
    }
    /** tileLaterで渡した分割画像を書き終えるまで待ちます。書き出しに失敗していれば、その例外を投げます。 */
    public synchronized void awaitWrites() throws IOException {
        IOException failure = null;
        while (!writes.isEmpty()) {
            try { writes.poll().get(); }
            catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("撮影画像の一時保存を待てません"); }
            catch (ExecutionException exception) {
                Throwable cause = exception.getCause();
                if (failure == null) failure = cause instanceof IOException ? (IOException) cause : new IOException("撮影画像を一時保存できません", cause);
            }
        }
        writing = false;
        if (failure != null) throw failure;
    }
    public void read(int x, int top, int w, int[] pixels) throws IOException {
        // 書き出し側も同じ作業領域を使うため、先に書き終えるのを待ちます。
        if (writing) awaitWrites();
        read(x, top, w, pixels, row(w));
    }
    /** 呼び出し側の作業領域を使い、読む位置を共有しないため、複数のスレッドから同時に呼べます。 */
    public void read(int x, int top, int w, int[] pixels, ByteBuffer scratch) throws IOException {
        if (writing) awaitWrites();
        if (scratch.capacity() < w * 4) throw new IllegalArgumentException("作業領域が足りません");
        scratch.clear(); scratch.limit(w * 4); long position = ((long) top * width + x) * 4;
        while (scratch.hasRemaining()) {
            int count = channel.read(scratch, position + scratch.position());
            if (count < 0) throw new IOException("撮影画像の読み込みが途中で終了しました");
        }
        scratch.flip(); scratch.asIntBuffer().get(pixels, 0, w);
    }
    @Override public void close() throws IOException {
        try { awaitWrites(); }
        catch (IOException ignored) { }
        finally { try { channel.close(); } finally { Files.deleteIfExists(file); } }
    }
}
