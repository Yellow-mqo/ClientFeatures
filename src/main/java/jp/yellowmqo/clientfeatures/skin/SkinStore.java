package jp.yellowmqo.clientfeatures.skin;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.apache.logging.log4j.LogManager;

/** 保存スキンを別スレッドで読み書きし、アカウントごとに取得結果を分離します。 */
final class SkinStore {
    private final ExecutorService worker;
    private File file;
    private Future<SkinCache.Data> reading, replacing;
    private SkinCache.Data current;

    SkinStore(ExecutorService worker) { this.worker = worker; }

    void open(File requested) {
        if (requested.equals(file)) return;
        if (reading != null) reading.cancel(true);
        file = requested;
        current = null;
        replacing = null;
        reading = worker.submit(() -> SkinCache.read(requested));
    }

    SkinCache.Data current() {
        if (reading != null && reading.isDone()) {
            current = result(reading, current);
            reading = null;
        }
        if (replacing != null && replacing.isDone()) {
            current = result(replacing, current);
            replacing = null;
            // 新しい取得結果を、起動時に読み込んだ古い保存分で上書きしません。
            if (reading != null) reading.cancel(true);
            reading = null;
        }
        return current;
    }

    void remember(byte[] png, boolean slim) {
        final File destination = file;
        final byte[] snapshot = png.clone();
        replacing = worker.submit(() -> {
            SkinCache.Data data = SkinCache.decode(snapshot, slim);
            try { SkinCache.write(destination, data); }
            catch (IOException exception) {
                LogManager.getLogger("ClientFeatures/SkinPreview").debug("スキンを保存できません", exception);
            }
            return data;
        });
    }

    private static SkinCache.Data result(Future<SkinCache.Data> future, SkinCache.Data fallback) {
        try { return future.get(); }
        catch (Exception exception) {
            LogManager.getLogger("ClientFeatures/SkinPreview").debug("保存スキンを使用できません", exception);
            return fallback;
        }
    }
}
