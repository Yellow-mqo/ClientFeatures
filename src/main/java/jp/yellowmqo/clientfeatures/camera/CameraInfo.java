package jp.yellowmqo.clientfeatures.camera;

import java.util.Arrays;
import java.util.Properties;

// 情報表示は撮影効果のプリセットから独立した共通設定です。
public final class CameraInfo {
    public static final String[] LABELS = {"レンズ・画角", "露出・明るさ", "縦横比・黒帯", "保存サイズ", "操作キー", "移動・視点速度", "移動操作の案内", "プレイヤー表示"};
    private static final String[] KEYS = {"lens", "exposure", "aspect", "size", "keys", "speed", "help", "player"};
    public final boolean[] visible = new boolean[LABELS.length];
    public int scale = 100;
    public boolean panelOnLeft;
    // 初期設定では「移動・視点速度」だけを隠します。
    private static final int HIDDEN_BY_DEFAULT = 5;
    public CameraInfo() { Arrays.fill(visible, true); visible[HIDDEN_BY_DEFAULT] = false; }
    public void write(Properties values) {
        values.setProperty("camera.info.scale", "" + scale);
        values.setProperty("camera.info.panelOnLeft", "" + panelOnLeft);
        for (int i = 0; i < KEYS.length; i++) values.setProperty("camera.info." + KEYS[i], "" + visible[i]);
    }
    public static CameraInfo read(Properties values) {
        CameraInfo result = new CameraInfo(); result.scale = CameraSettings.number(values, "camera.info.scale", 100, 50, 200);
        result.panelOnLeft = Boolean.parseBoolean(values.getProperty("camera.info.panelOnLeft", "false"));
        for (int i = 0; i < KEYS.length; i++) result.visible[i] = Boolean.parseBoolean(values.getProperty("camera.info." + KEYS[i], Boolean.toString(result.visible[i])));
        return result;
    }
    public void validate() { if (scale < 50 || scale > 200) throw new IllegalArgumentException("情報表示の大きさは50-200%で指定してください"); }
}
