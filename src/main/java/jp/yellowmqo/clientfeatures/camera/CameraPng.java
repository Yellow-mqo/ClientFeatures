package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

// PNGを行のまとまり(帯)ごとに変換・圧縮し、帯の順に1本の圧縮データへつなげます。
// 帯は複数のスレッドで並行に処理し、処理中の帯の数を抑えて、推奨画素数を超えた場合もメモリーの増加を抑えます。
// 出力はスレッド数に関係なく同じバイト列になります。
public final class CameraPng {
    /** 1つの帯の行数です。帯の境目では圧縮の辞書が切れるため、小さすぎると圧縮率が下がります。 */
    static final int BAND_ROWS = 64;
    /**
     * 圧縮レベルです。行ごとの絞り込みで値が0付近に集まるため、最も速いレベルでも、絞り込みなし・既定レベルより小さくなります
     * (4108x2738の実写真で、絞り込みなし・既定レベルの8.6 MB・1.4秒に対し、7.3 MB・0.9秒。どちらも1スレッド)。
     */
    static final int LEVEL = Deflater.BEST_SPEED;
    /** ゲームの描画を妨げないよう、コアの半分までにします。 */
    static final int THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final ExecutorService PARALLEL = Executors.newFixedThreadPool(THREADS, task -> {
        Thread thread = new Thread(task, "ClientFeatures-Camera-Png");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    private CameraPng() {}
    public static void write(OutputStream output, CameraRaster raster, CameraGeometry geometry, CameraSettings settings) throws IOException {
        write(output, raster, geometry, settings, null, THREADS);
    }
    /** timingsを渡すと、各段階の時間を記録します。 */
    static void write(OutputStream output, CameraRaster raster, CameraGeometry geometry, CameraSettings settings, CameraTimings timings) throws IOException {
        write(output, raster, geometry, settings, timings, THREADS);
    }
    /** threadsが1以下なら、呼び出したスレッドだけで処理します。 */
    static void write(OutputStream output, CameraRaster raster, CameraGeometry geometry, CameraSettings settings, CameraTimings timings, int threads) throws IOException {
        write(output, raster, geometry, settings, timings, threads, false);
    }
    /** embedSettingsがtrueなら、撮影設定をiTXtとeXIfのチャンクで画像データの前に埋め込みます(CameraMetadata)。 */
    static void write(OutputStream output, CameraRaster raster, CameraGeometry geometry, CameraSettings settings, CameraTimings timings, boolean embedSettings) throws IOException {
        write(output, raster, geometry, settings, timings, THREADS, embedSettings);
    }
    static void write(OutputStream output, CameraRaster raster, CameraGeometry geometry, CameraSettings settings, CameraTimings timings, int threads,
                      boolean embedSettings) throws IOException {
        DataOutputStream png = new DataOutputStream(output); png.writeLong(0x89504E470D0A1A0AL);
        ByteArrayOutputStream header = new ByteArrayOutputStream(); DataOutputStream h = new DataOutputStream(header);
        h.writeInt(geometry.outputWidth); h.writeInt(geometry.outputHeight); h.write(new byte[] {8, 2, 0, 0, 0}); chunk(png, "IHDR", header.toByteArray(), 13);
        if (embedSettings) {
            byte[] exif = CameraMetadata.exif(settings, geometry.outputWidth, geometry.outputHeight);
            chunk(png, "eXIf", exif, exif.length);
            for (java.util.Map.Entry<String, String> text : CameraMetadata.texts(settings).entrySet()) {
                byte[] data = CameraMetadata.itxt(text.getKey(), text.getValue());
                chunk(png, "iTXt", data, data.length);
            }
        }
        long waited = CameraTimings.now(timings);
        raster.awaitWrites();
        CameraTimings.add(timings, "一時ファイルの書き出し待ち", waited);
        int[] crop = raster.width == geometry.renderWidth && raster.height == geometry.renderHeight
            ? geometry.crop : settings.crop(raster.width, raster.height);
        Rows rows = new Rows(raster, geometry, crop, settings.gain(), timings);
        PngData blocks = new PngData(png, timings);
        // zlibの先頭(最速の圧縮)です。各帯は見出しのない圧縮データで、最後の帯だけが終端を持ちます。
        blocks.write(0x78); blocks.write(0x01);
        int bands = (geometry.outputHeight + BAND_ROWS - 1) / BAND_ROWS;
        boolean parallel = threads > 1 && bands > 1;
        ArrayDeque<Future<Band>> queue = new ArrayDeque<>();
        long adler = 1; int next = 0;
        try {
            for (int band = 0; band < bands; band++) {
                while (next < bands && (!parallel || queue.size() < threads * 2)) {
                    Callable<Band> task = rows.band(next, next == bands - 1);
                    if (parallel) queue.addLast(PARALLEL.submit(task));
                    else queue.addLast(java.util.concurrent.CompletableFuture.completedFuture(task.call()));
                    next++;
                }
                long since = CameraTimings.now(timings);
                Band done = take(queue.removeFirst());
                CameraTimings.add(timings, "帯の完成待ち", since);
                blocks.write(done.compressed, 0, done.compressed.length);
                adler = combine(adler, done.adler, done.length);
            }
        } catch (IOException | RuntimeException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IOException("PNGを作成できません", exception);
        } finally {
            for (Future<Band> pending : queue) pending.cancel(true);
        }
        blocks.write((int) (adler >>> 24)); blocks.write((int) (adler >>> 16)); blocks.write((int) (adler >>> 8)); blocks.write((int) adler);
        blocks.flush(); chunk(png, "IEND", new byte[0], 0); png.flush();
        if (timings != null) timings.note(geometry.outputWidth + "x" + geometry.outputHeight + "・元画像" + raster.width + "x" + raster.height
            + "・圧縮後" + blocks.total / 1024 / 1024 + " MB・" + (parallel ? threads : 1) + "スレッド");
    }

    private static Band take(Future<Band> future) throws IOException {
        try { return future.get(); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("PNGの作成が中断されました"); }
        catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException("PNGを作成できません", cause);
        }
    }

    /** 2つのデータのAdler-32を、つなげたデータのAdler-32にまとめます(zlibのadler32_combineと同じ計算)。 */
    static long combine(long first, long second, long secondLength) {
        final long base = 65521;
        long remainder = secondLength % base;
        long sum1 = first & 0xFFFF, sum2 = remainder * sum1 % base;
        sum1 += (second & 0xFFFF) + base - 1;
        sum2 += (first >>> 16 & 0xFFFF) + (second >>> 16 & 0xFFFF) + base - remainder;
        if (sum1 >= base) sum1 -= base;
        if (sum1 >= base) sum1 -= base;
        if (sum2 >= base << 1) sum2 -= base << 1;
        if (sum2 >= base) sum2 -= base;
        return sum1 | sum2 << 16;
    }

    private static final class Band {
        final byte[] compressed; final long adler; final long length;
        Band(byte[] compressed, long adler, long length) { this.compressed = compressed; this.adler = adler; this.length = length; }
    }

    // 撮影画像の1行を、切り抜き・拡大縮小・露出・黒帯を適用したRGBの1行に変換します。帯ごとに1つ使い、スレッド間で共有しません。
    private static final class Rows {
        final CameraRaster raster; final CameraGeometry geometry; final int[] crop; final double gain; final CameraTimings timings;
        final int rowBytes;
        Rows(CameraRaster raster, CameraGeometry geometry, int[] crop, double gain, CameraTimings timings) {
            this.raster = raster; this.geometry = geometry; this.crop = crop; this.gain = gain; this.timings = timings;
            rowBytes = geometry.outputWidth * 3;
        }

        Callable<Band> band(int index, boolean last) {
            return () -> {
                int start = index * BAND_ROWS, end = Math.min(geometry.outputHeight, start + BAND_ROWS);
                Converter converter = new Converter();
                long since = CameraTimings.now(timings);
                byte[] previous = new byte[rowBytes], current = new byte[rowBytes];
                // Up・Average・Paethの絞り込みは前の行を使うため、帯の最初の行の1つ前も変換します。
                if (start > 0) converter.row(start - 1, previous);
                byte[] filtered = new byte[(end - start) * (rowBytes + 1)];
                Filter filter = new Filter(rowBytes);
                for (int y = start; y < end; y++) {
                    converter.row(y, current);
                    filter.apply(current, previous, filtered, (y - start) * (rowBytes + 1));
                    byte[] swap = previous; previous = current; current = swap;
                }
                CameraTimings.add(timings, "画素の変換と絞り込み(並列・合計)", since);
                since = CameraTimings.now(timings);
                Adler32 adler = new Adler32(); adler.update(filtered, 0, filtered.length);
                byte[] compressed = deflate(filtered, last);
                CameraTimings.add(timings, "圧縮(並列・合計)", since);
                return new Band(compressed, adler.getValue(), filtered.length);
            };
        }

        final class Converter {
            final int[] a = new int[crop[2]], b = new int[crop[2]];
            final ByteBuffer scratch = ByteBuffer.allocate(crop[2] * 4);
            int cachedTop = -1, cachedBottom = -1;

            void row(int y, byte[] scanline) throws IOException {
                java.util.Arrays.fill(scanline, (byte) 0);
                int contentY = y - geometry.contentY;
                if (contentY < 0 || contentY >= geometry.contentHeight) return;
                double sourceY = Math.max(0, Math.min(crop[3] - 1, (contentY + 0.5) * crop[3] / geometry.contentHeight - 0.5));
                int top = (int) sourceY, bottom = Math.min(top + 1, crop[3] - 1); double fy = sourceY - top;
                if (top != cachedTop) {
                    // 下の行を前回読んでいれば、上の行として使い回します。
                    if (top == cachedBottom) { System.arraycopy(b, 0, a, 0, a.length); }
                    else raster.read(crop[0], crop[1] + top, a.length, a, scratch);
                    cachedTop = top; cachedBottom = -1;
                }
                boolean vertical = fy != 0;
                if (vertical && bottom != cachedBottom) { raster.read(crop[0], crop[1] + bottom, b.length, b, scratch); cachedBottom = bottom; }
                int base = geometry.contentX * 3;
                if (a.length == geometry.contentWidth && !vertical) {
                    // 等倍で行も一致するときは補間を省きます。補間の結果と同じ値になります。
                    for (int x = 0; x < a.length; x++) {
                        int pixel = a[x];
                        put(scanline, base + x * 3, CameraExposure.adjust(pixel >> 16 & 255, pixel >> 8 & 255, pixel & 255, gain));
                    }
                    return;
                }
                int[] lower = vertical ? b : a;
                for (int x = 0; x < geometry.contentWidth; x++) {
                    double sourceX = Math.max(0, Math.min(a.length - 1, (x + 0.5) * a.length / geometry.contentWidth - 0.5));
                    int left = (int) sourceX, right = Math.min(left + 1, a.length - 1); double fx = sourceX - left;
                    put(scanline, base + x * 3, CameraExposure.adjust(
                        interpolate(a, lower, left, right, fx, fy, 16),
                        interpolate(a, lower, left, right, fx, fy, 8),
                        interpolate(a, lower, left, right, fx, fy, 0), gain));
                }
            }
        }
    }

    private static void put(byte[] scanline, int offset, int rgb) {
        scanline[offset] = (byte) (rgb >> 16);
        scanline[offset + 1] = (byte) (rgb >> 8);
        scanline[offset + 2] = (byte) rgb;
    }

    private static int interpolate(int[] top, int[] bottom, int left, int right, double fx, double fy, int shift) {
        double upper = (top[left] >> shift & 255) * (1 - fx) + (top[right] >> shift & 255) * fx;
        double lower = (bottom[left] >> shift & 255) * (1 - fx) + (bottom[right] >> shift & 255) * fx;
        return (int) Math.round(upper * (1 - fy) + lower * fy);
    }

    /** 最後の帯は終端まで、それ以外は区切り(SYNC_FLUSH)まで圧縮し、次の帯をそのままつなげられるようにします。 */
    private static byte[] deflate(byte[] input, boolean last) {
        Deflater deflater = new Deflater(LEVEL, true);
        try {
            deflater.setInput(input);
            ByteArrayOutputStream output = new ByteArrayOutputStream(Math.max(64, input.length / 2));
            byte[] buffer = new byte[65536];
            if (last) {
                deflater.finish();
                while (!deflater.finished()) output.write(buffer, 0, deflater.deflate(buffer));
            } else {
                int count;
                do { count = deflater.deflate(buffer, 0, buffer.length, Deflater.SYNC_FLUSH); output.write(buffer, 0, count); }
                while (count == buffer.length);
            }
            return output.toByteArray();
        } finally { deflater.end(); }
    }

    // PNGの行ごとの絞り込み(フィルター)を5種類試し、差の絶対値の合計が最も小さいものを選びます(libpngと同じ目安)。
    // 隣の画素との差にすると値が0付近に集まり、圧縮が速く小さくなります。復元される画素は変わりません。
    private static final class Filter {
        private final byte[][] candidates;
        Filter(int rowBytes) { candidates = new byte[5][rowBytes]; }

        void apply(byte[] row, byte[] previous, byte[] output, int offset) {
            int best = 0; long bestSum = Long.MAX_VALUE;
            for (int type = 0; type < 5; type++) {
                byte[] candidate = candidates[type]; long sum = 0;
                for (int i = 0; i < row.length; i++) {
                    int left = i >= 3 ? row[i - 3] & 255 : 0, up = previous[i] & 255, upLeft = i >= 3 ? previous[i - 3] & 255 : 0;
                    int predictor;
                    switch (type) {
                        case 0: predictor = 0; break;
                        case 1: predictor = left; break;
                        case 2: predictor = up; break;
                        case 3: predictor = (left + up) >>> 1; break;
                        default: predictor = paeth(left, up, upLeft); break;
                    }
                    byte value = (byte) (row[i] - predictor);
                    candidate[i] = value; sum += Math.abs(value);
                    if (sum >= bestSum) break;
                }
                if (sum < bestSum) { bestSum = sum; best = type; }
            }
            output[offset] = (byte) best;
            System.arraycopy(candidates[best], 0, output, offset + 1, row.length);
        }

        private static int paeth(int left, int up, int upLeft) {
            int estimate = left + up - upLeft;
            int distanceLeft = Math.abs(estimate - left), distanceUp = Math.abs(estimate - up), distanceUpLeft = Math.abs(estimate - upLeft);
            if (distanceLeft <= distanceUp && distanceLeft <= distanceUpLeft) return left;
            return distanceUp <= distanceUpLeft ? up : upLeft;
        }
    }

    private static void chunk(DataOutputStream output, String type, byte[] bytes, int length) throws IOException {
        byte[] label = type.getBytes(StandardCharsets.US_ASCII); CRC32 crc = new CRC32(); crc.update(label); crc.update(bytes, 0, length);
        output.writeInt(length); output.write(label); output.write(bytes, 0, length); output.writeInt((int) crc.getValue());
    }
    private static final class PngData extends OutputStream {
        private final DataOutputStream output; private final byte[] bytes = new byte[65536]; private int length; private long total;
        private final CameraTimings timings;
        PngData(DataOutputStream output, CameraTimings timings) { this.output = output; this.timings = timings; }
        @Override public void write(int value) throws IOException { bytes[length++] = (byte) value; if (length == bytes.length) flush(); }
        @Override public void write(byte[] source, int start, int count) throws IOException {
            while (count > 0) { int size = Math.min(count, bytes.length - length); System.arraycopy(source, start, bytes, length, size);
                length += size; start += size; count -= size; if (length == bytes.length) flush(); }
        }
        // ファイルへ書く時間を別に数えます。
        @Override public void flush() throws IOException {
            if (length > 0) {
                long since = CameraTimings.now(timings);
                chunk(output, "IDAT", bytes, length); total += length; length = 0;
                CameraTimings.add(timings, "ファイルへの書き込み", since);
            }
        }
    }
}
