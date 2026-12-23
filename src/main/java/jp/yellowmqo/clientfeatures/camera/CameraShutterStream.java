package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// 露光中に取り込んだフレームを、別のスレッドで直前のフレームと順に合成します。
// 画素の配列は使い回し、空きがなければ取り込みを見送ります(合成が追いつくまでの間引き)。
final class CameraShutterStream implements AutoCloseable {
    /** 使い回す画素の配列の最小数です。合成中の2枚と、待っている2枚の分です。 */
    static final int BUFFERS = 4;
    /** 合成待ちの画像に使うメモリの上限です。短い露光は全フレームをため、長い露光は合成しながら取り込みます。 */
    static final long MEMORY = 160L * 1024 * 1024;
    static final int MAX_BUFFERS = 48;

    /** 画面の大きさから、使い回す配列の数を決めます。 */
    static int buffers(int width, int height) {
        long bytes = 4L * width * height;
        return (int) Math.max(BUFFERS, Math.min(MAX_BUFFERS, MEMORY / Math.max(1, bytes)));
    }
    private final CameraShutterBlur blur;
    private final double seconds;
    private final int pixels;
    private final ArrayBlockingQueue<int[]> free;
    private final ExecutorService worker;
    private Future<?> last;
    private boolean started;
    private int submitted;
    private volatile Throwable failure;

    CameraShutterStream(int width, int height, double seconds) {
        this(new CameraShutterBlur(width, height), width, height, seconds, buffers(width, height));
    }

    CameraShutterStream(CameraShutterBlur blur, int width, int height, double seconds, int buffers) {
        this.blur = blur;
        this.seconds = seconds;
        pixels = Math.multiplyExact(width, height);
        free = new ArrayBlockingQueue<>(buffers);
        for (int i = 0; i < buffers; i++) free.add(new int[0]);
        worker = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "ClientFeatures Camera Shutter");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** 空いている画素の配列を返します。合成が追いついていなければnullです。 */
    int[] acquire() {
        int[] buffer = free.poll();
        if (buffer == null) return null;
        return buffer.length == pixels ? buffer : new int[pixels];
    }

    /** 今すぐ使える配列の数です。 */
    int spare() { return free.size(); }

    /**
     * 次に取り込むまでに空ける時間(ナノ秒)です。残りの配列を残りの露光時間に均等に割り振ります。
     * 合成が速く配列が戻ってくるほど間隔は短くなり、追いつけば毎フレーム取り込みます。
     */
    static long spacing(long remaining, int spare) {
        if (spare <= 0) return Long.MAX_VALUE;
        return Math.max(0, remaining) / spare;
    }

    /** 取り込んだ画素を、取り込んだ順に合成へ回します。 */
    void submit(long time, int[] buffer) {
        CameraShutterCapture.Frame frame = new CameraShutterCapture.Frame(time, buffer);
        boolean first = !started;
        started = true;
        submitted++;
        last = worker.submit(() -> {
            if (failure != null) return;
            try {
                if (first) blur.start(frame, seconds);
                else free.offer(blur.add(frame));
            } catch (Throwable exception) {
                failure = exception;
            }
        });
    }

    /** 合成に失敗していたら、その例外を投げます。失敗すると配列が戻らず取り込みが進まないため、撮影側で毎フレーム確かめます。 */
    void check() {
        Throwable cause = failure;
        if (cause == null) return;
        if (cause instanceof RuntimeException) throw (RuntimeException) cause;
        if (cause instanceof Error) throw (Error) cause;
        throw new IllegalStateException("シャッター画像を合成できません", cause);
    }

    /** 取り込んだフレームの数です。 */
    int submitted() { return submitted; }

    /** 送ったフレームをすべて合成し終えるのを待ち、画像に仕上げます。 */
    CameraRaster finish() throws IOException {
        if (!started) throw new IllegalStateException("シャッター画像を取り込めませんでした");
        try {
            if (last != null) last.get();
            check();
            return worker.submit(blur::finish).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("シャッター画像の合成が中断されました", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException("シャッター画像を合成できません", cause);
        }
    }

    @Override public void close() { worker.shutdownNow(); }
}
