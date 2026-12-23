package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.apache.logging.log4j.LogManager;

// ギャラリーの画像を別のスレッドで読み込みます。読み込んだ画素はゲームのスレッドが受け取ってテクスチャーにします。
// 新しく頼んだものから順に読み、スクロールなどで表示しなくなったものは読まずに飛ばします。
final class CameraGalleryLoader implements AutoCloseable {
    enum Kind { THUMBNAIL, FULL }

    static final class Result {
        final Kind kind;
        final Path path;
        /** 頼んだときの大きさの段階です。大きいほど細かい画像です。 */
        final int level;
        final CameraGalleryImages.Decoded image;
        final CameraPngInfo info;
        final String error;
        /** 表示しなくなったため読まずに飛ばした結果です。 */
        boolean skipped() { return image == null && error == null; }
        Result(Kind kind, Path path, int level, CameraGalleryImages.Decoded image, CameraPngInfo info, String error) {
            this.kind = kind; this.path = path; this.level = level; this.image = image; this.info = info; this.error = error;
        }
    }

    private static final class Task {
        final Kind kind; final Path path; final int width, height, level;
        Task(Kind kind, Path path, int width, int height, int level) { this.level = level; this.kind = kind; this.path = path; this.width = width; this.height = height; }
    }

    private final Deque<Task> queue = new ArrayDeque<Task>();
    private final ConcurrentLinkedQueue<Result> results = new ConcurrentLinkedQueue<Result>();
    private final Thread[] workers;
    private volatile boolean closed;
    private volatile Set<Path> wantedThumbnails = Collections.emptySet(), wantedFull = Collections.emptySet();

    CameraGalleryLoader(int threads) {
        workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(this::run, "ClientFeatures-Gallery-" + (i + 1));
            workers[i].setDaemon(true);
            workers[i].setPriority(Thread.MIN_PRIORITY + 1);
            workers[i].start();
        }
    }

    /** 表示中(と次に表示しそう)のサムネイルです。ここにないサムネイルは読みません。 */
    void wantThumbnails(Set<Path> paths) { wantedThumbnails = paths; }
    /** 拡大表示中の写真とその前後です。ここにない写真は拡大表示用に読みません。 */
    void wantFull(Set<Path> paths) { wantedFull = paths; }

    void request(Kind kind, Path path, int width, int height, int level) {
        synchronized (queue) {
            queue.addFirst(new Task(kind, path, width, height, level));
            queue.notifyAll();
        }
    }

    Result poll() { return results.poll(); }

    private boolean wanted(Task task) {
        return (task.kind == Kind.FULL ? wantedFull : wantedThumbnails).contains(task.path);
    }

    private void run() {
        while (!closed) {
            Task task;
            synchronized (queue) {
                while (queue.isEmpty() && !closed) {
                    try { queue.wait(); } catch (InterruptedException interrupted) { return; }
                }
                if (closed) return;
                task = queue.pollFirst();
            }
            // 飛ばしたことも知らせ、また表示したときに頼み直せるようにします(画像も誤りもない結果)。
            results.add(wanted(task) ? load(task) : new Result(task.kind, task.path, task.level, null, null, null));
        }
    }

    private static Result load(Task task) {
        try {
            CameraPngInfo info = null;
            if (task.kind == Kind.FULL) {
                try (InputStream input = Files.newInputStream(task.path)) { info = CameraPngInfo.read(input); }
                catch (IOException exception) { info = null; }
            }
            CameraGalleryImages.Decoded image = CameraGalleryImages.decode(task.path, task.width, task.height);
            return new Result(task.kind, task.path, task.level, image, info, null);
        } catch (IOException exception) {
            return new Result(task.kind, task.path, task.level, null, null, "読み込めません");
        } catch (OutOfMemoryError error) {
            LogManager.getLogger("ClientFeatures/Camera").warn("ギャラリーの画像を読み込むメモリーが足りません: " + task.path.getFileName());
            return new Result(task.kind, task.path, task.level, null, null, "メモリーが足りません");
        } catch (RuntimeException exception) {
            LogManager.getLogger("ClientFeatures/Camera").warn("ギャラリーの画像を読み込めません: " + task.path.getFileName(), exception);
            return new Result(task.kind, task.path, task.level, null, null, "読み込めません");
        }
    }

    @Override public void close() {
        closed = true;
        synchronized (queue) { queue.clear(); queue.notifyAll(); }
        results.clear();
    }
}
