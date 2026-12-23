package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;

// 実行中の設定を重複保持せず、共通設定画面の保存・破棄に従います。
public final class CameraConfig {
    private CameraConfig() {}
    public static boolean enabled() { return UnifiedConfig.bool("camera.enabled", false); }
    /** タイトル画面とEscメニューにギャラリーのボタンを出すかです。Cameraが無効なら出しません。 */
    public static boolean galleryButton() { return enabled() && UnifiedConfig.bool("camera.storage.galleryButton", false); }
    /** 保存済みの保存先です。 */
    public static CameraStorage storage() { return CameraStorage.read(UnifiedConfig.snapshot()); }
    public static CameraProfiles snapshot() { return CameraProfiles.read(UnifiedConfig.snapshot()); }
    public static void save(CameraProfiles profiles) {
        profiles.validate(); Properties p = profiles.properties();
        p.setProperty("camera.enabled", "" + enabled()); UnifiedConfig.save("camera", p);
    }
    public static void setEnabled(boolean enabled) {
        Properties p = snapshot().properties(); p.setProperty("camera.enabled", "" + enabled);
        UnifiedConfig.save("camera", p);
    }
}
