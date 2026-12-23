package jp.yellowmqo.clientfeatures.camera;

// 大きい画像は同じ保存サイズで連続して撮影操作をした場合だけ受け付けます。
final class CameraApproval {
    private String pending = "";
    private static String key(CameraGeometry value) { return value.renderWidth + ":" + value.renderHeight + ":" + value.outputWidth + ":" + value.outputHeight; }
    boolean waiting(CameraGeometry value) { return pending.equals(key(value)); }
    void synchronize(CameraGeometry value) { if (!waiting(value)) pending = ""; }
    boolean request(CameraGeometry value, int textureLimit) {
        if (!value.exceedsRecommended(textureLimit) || waiting(value)) { pending = ""; return true; }
        pending = key(value); return false;
    }
}
