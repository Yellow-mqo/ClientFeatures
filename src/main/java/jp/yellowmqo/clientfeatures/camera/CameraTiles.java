package jp.yellowmqo.clientfeatures.camera;

// 描画先はウィンドウと同じ大きさのまま、投影範囲だけを移動します。
public final class CameraTiles {
    private CameraTiles() {}
    public static double zoom(int fullHeight, int viewportHeight) { return fullHeight / (double) viewportHeight; }
    public static double yaw(double zoom, int left, int viewportWidth) { return zoom - 1 - 2.0 * left / viewportWidth; }
    public static double pitch(double zoom, int bottom, int viewportHeight) { return -(zoom - 1 - 2.0 * bottom / viewportHeight); }
}
