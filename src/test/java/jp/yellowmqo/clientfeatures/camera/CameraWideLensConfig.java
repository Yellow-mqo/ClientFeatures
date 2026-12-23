package jp.yellowmqo.clientfeatures.camera;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

/** テスト用に、110度超の超広角(実験的機能)の有効・無効を一時ファイルの設定で用意します。 */
final class CameraWideLensConfig {
    private CameraWideLensConfig() {}
    static void use(boolean enabled) {
        try {
            File file = File.createTempFile("clientfeatures-widelens", ".properties");
            file.deleteOnExit();
            Properties p = new Properties();
            p.setProperty(CameraSettings.WIDE_LENS_KEY, "" + enabled);
            try (OutputStream output = new FileOutputStream(file)) { p.store(output, null); }
            UnifiedConfig.initialize(file);
        } catch (IOException exception) { throw new IllegalStateException(exception); }
    }
}
