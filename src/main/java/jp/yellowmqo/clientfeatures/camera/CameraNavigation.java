package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

// 操作速度は撮影設定のプリセットから独立させます。
public final class CameraNavigation {
    enum FollowMode {
        OFF("なし", "false"), POSITION("位置のみ", "true"),
        VEHICLE_VIEW("乗り物の回転", "vehicleView"), LIVE_VIEW("現在の視点", "liveView");

        final String label, savedValue;
        FollowMode(String label, String savedValue) { this.label = label; this.savedValue = savedValue; }
        /** 目の位置を中心に、視点の回転に合わせてカメラの位置を回り込ませます。 */
        boolean followsEye() { return this == VEHICLE_VIEW || this == LIVE_VIEW; }
    }
    /** 削除した「起動時の視点」の保存値です。動きがほぼ同じ「位置のみ」として読み込みます。 */
    private static final String REMOVED_INITIAL_VIEW = "initialView";

    public double movement = 5, look = 1;
    FollowMode followMode = FollowMode.OFF;
    /** 回り込む追従モードで、視点が回った分だけカメラの向きも回します。 */
    boolean followView;
    /** 実際にカメラの向きを回すかです。回り込まない追従モードでは回しません。 */
    boolean followsView() { return followView && followMode.followsEye(); }
    public void write(Properties p) {
        p.setProperty("camera.navigation.movement", "" + movement); p.setProperty("camera.navigation.look", "" + look);
        p.setProperty("camera.navigation.followPlayer", followMode.savedValue);
        p.setProperty("camera.navigation.followView", "" + followView);
    }
    public static CameraNavigation read(Properties p) {
        CameraNavigation value = new CameraNavigation();
        value.movement = read(p, "movement", 5, 0.05, 20); value.look = read(p, "look", 1, 0.05, 2);
        String savedMode = p.getProperty("camera.navigation.followPlayer");
        for (FollowMode mode : FollowMode.values()) if (mode.savedValue.equalsIgnoreCase(savedMode)) value.followMode = mode;
        if (REMOVED_INITIAL_VIEW.equalsIgnoreCase(savedMode)) value.followMode = FollowMode.POSITION;
        value.followView = Boolean.parseBoolean(p.getProperty("camera.navigation.followView"));
        return value;
    }
    private static double read(Properties p, String key, double fallback, double min, double max) {
        try { double value = Double.parseDouble(p.getProperty("camera.navigation." + key)); return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }
    public void validate() {
        if (!Double.isFinite(movement) || !Double.isFinite(look) || movement < 0.05 || movement > 20 || look < 0.05 || look > 2)
            throw new IllegalArgumentException("移動・視点の速度が範囲外です");
    }
}
