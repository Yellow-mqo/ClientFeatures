package jp.yellowmqo.clientfeatures.camera;

import java.util.Locale;

/** 撮影の通知(チャット)をクリックしたときの動作です。 */
public enum CameraNotificationClick {
    GALLERY("ギャラリーで開く"), IMAGE("画像を開く"), FOLDER("フォルダーを開く");

    static final CameraNotificationClick DEFAULT = IMAGE;
    final String label;
    CameraNotificationClick(String label) { this.label = label; }

    String key() { return name().toLowerCase(Locale.ROOT); }
    static CameraNotificationClick read(String value) {
        for (CameraNotificationClick click : values()) if (click.key().equals(value)) return click;
        return DEFAULT;
    }
}
