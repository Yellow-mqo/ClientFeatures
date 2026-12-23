package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

// 保存先はプリセットから独立した共通設定として扱います。
// embedSettingsは、撮影設定を写真のPNGへ埋め込むかです(初期値は無効)。
// galleryButtonは、タイトル画面とEscメニューにギャラリーのボタンを出すかです(初期値は無効)。
// notificationClickは、撮影の通知(チャット)をクリックしたときの動作です(初期値は画像を開く)。
public final class CameraStorage {
    public String folder = "", prefix = "camera";
    public boolean embedSettings, galleryButton;
    public CameraNotificationClick notificationClick = CameraNotificationClick.DEFAULT;
    public void write(Properties p) {
        p.setProperty("camera.storage.folder", folder); p.setProperty("camera.storage.prefix", prefix);
        p.setProperty("camera.storage.embedSettings", "" + embedSettings);
        p.setProperty("camera.storage.galleryButton", "" + galleryButton);
        p.setProperty("camera.storage.notificationClick", notificationClick.key());
    }
    public static CameraStorage read(Properties p) {
        CameraStorage result = new CameraStorage();
        result.folder = p.getProperty("camera.storage.folder", p.getProperty("camera.current.folder", ""));
        result.prefix = p.getProperty("camera.storage.prefix", p.getProperty("camera.current.prefix", "camera"));
        result.embedSettings = Boolean.parseBoolean(p.getProperty("camera.storage.embedSettings", "false"));
        result.galleryButton = Boolean.parseBoolean(p.getProperty("camera.storage.galleryButton", "false"));
        result.notificationClick = CameraNotificationClick.read(p.getProperty("camera.storage.notificationClick"));
        return result;
    }
    public void validate() { CameraSettings.validateDestination(folder, prefix); }
    public CameraStorage copy() { CameraStorage result = new CameraStorage(); result.folder = folder; result.prefix = prefix; result.embedSettings = embedSettings; result.galleryButton = galleryButton; result.notificationClick = notificationClick; return result; }
}
