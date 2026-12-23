package jp.yellowmqo.clientfeatures.core;

public final class LogoGeometry {
    private LogoGeometry() {}
    public static float x(float original) {
        StartupAssets.Size size = customSize();
        // 奇数サイズでも画像の端を整数の座標に合わせます。
        return size == null ? original : 320 - size.width / 2 + (original - 64) * size.width / 512;
    }
    public static float y(float original) {
        StartupAssets.Size size = customSize();
        return size == null ? original : 240 - size.height / 2 + (original + 16) * size.height / 512;
    }
    private static StartupAssets.Size customSize() {
        return Theme.snapshot().enabled ? StartupAssets.imageSize(Theme.appearance().logo) : null;
    }
}
