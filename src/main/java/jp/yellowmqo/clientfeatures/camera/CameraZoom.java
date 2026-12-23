package jp.yellowmqo.clientfeatures.camera;

// 保存する目標画角と描画中の画角を分け、ホイールの変化だけを時間に応じて滑らかにします。
final class CameraZoom {
    private double current = Double.NaN, target = Double.NaN;
    private long previous;

    void reset(double fov, long now) { current = target = fov; previous = now; }

    void wheel(CameraSettings settings, int direction, long now) {
        sample(settings.fov, now);
        settings.zoom(direction); target = settings.fov;
    }

    double sample(double fov, long now) {
        // スライダーやプリセットによる変更は補間せず、その場で反映します。
        if (!Double.isFinite(current) || fov != target) reset(fov, now);
        double seconds = Math.max(0, (now - previous) / 1_000_000_000.0); previous = now;
        // 画角ではなく像の倍率を補間し、広角・望遠のどちらでも自然なズームにします。
        double from = Math.log(CameraSettings.focalLengthFor(current));
        double to = Math.log(CameraSettings.focalLengthFor(target));
        double remaining = (from - to) * Math.exp(-seconds / 0.06);
        current = Math.abs(remaining) < 0.0001 ? target : CameraSettings.fieldOfView(Math.exp(to + remaining));
        return current;
    }
}
