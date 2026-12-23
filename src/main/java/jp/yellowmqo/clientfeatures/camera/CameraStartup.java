package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

final class CameraStartup {
    private static final String KEY = "camera.startup.";
    private static final double DEFAULT_FOV = new CameraSettings().fov;
    boolean resetFov, millimeters;
    // 実験的機能: 110度を超える超広角(3方向から描いて合成)を使えるようにします。
    boolean wideLens;
    // カメラの映像をSpoutで他のソフトへ送ります。保存名は、実験的機能だった頃の設定を引き継ぐため変えません。
    boolean spout;
    String value = Double.toString(DEFAULT_FOV);

    Properties properties() {
        Properties result = new Properties();
        result.setProperty(KEY + "resetFov", "" + resetFov);
        result.setProperty(KEY + "millimeters", "" + millimeters);
        result.setProperty(KEY + "value", value);
        result.setProperty(CameraSettings.WIDE_LENS_KEY, "" + wideLens);
        result.setProperty(CameraSpout.KEY, "" + spout);
        return result;
    }

    static CameraStartup read(Properties source) {
        CameraStartup result = new CameraStartup();
        result.resetFov = Boolean.parseBoolean(source.getProperty(KEY + "resetFov"));
        result.millimeters = Boolean.parseBoolean(source.getProperty(KEY + "millimeters"));
        result.wideLens = Boolean.parseBoolean(source.getProperty(CameraSettings.WIDE_LENS_KEY));
        result.spout = Boolean.parseBoolean(source.getProperty(CameraSpout.KEY));
        result.value = source.getProperty(KEY + "value", result.display(DEFAULT_FOV));
        if (!result.validValue()) {
            result.value = result.display(DEFAULT_FOV);
        }
        return result;
    }

    private String display(double fov) {
        return Double.toString(millimeters ? CameraSettings.focalLengthFor(fov) : fov);
    }

    boolean validValue() {
        try {
            double number = Double.parseDouble(value);
            return millimeters ? number >= CameraSettings.MIN_FOCAL_LENGTH && number <= CameraSettings.MAX_FOCAL_LENGTH
                : number >= CameraSettings.MIN_FOV && number <= CameraSettings.MAX_FOV;
        } catch (NumberFormatException invalid) { return false; }
    }

    private double fov() {
        double number = Double.parseDouble(value);
        return millimeters ? CameraSettings.fieldOfView(number) : number;
    }

    void changeUnit() {
        double angle = validValue() ? fov() : DEFAULT_FOV;
        millimeters = !millimeters;
        value = display(angle);
    }

    void apply(CameraSettings settings) {
        if (resetFov) settings.fov = Math.min(fov(), wideLens ? CameraSettings.MAX_FOV : CameraSettings.STANDARD_MAX_FOV);
    }

    void validate() {
        if (!validValue()) throw new IllegalArgumentException(millimeters ? "起動時の焦点距離が範囲外です" : "起動時の画角は0.5-180度で指定してください");
    }
}
