package jp.yellowmqo.clientfeatures.camera;

// 描画解像度と保存解像度を分け、拡大撮影では実際に高解像度で描き直します。
public final class CameraGeometry {
    public static final long MAX_PIXELS = 33_554_432L;
    public final int renderWidth, renderHeight, outputWidth, outputHeight;
    public final int[] crop;
    public final int contentX, contentY, contentWidth, contentHeight;
    public CameraGeometry(int width, int height, CameraSettings settings, int maxTextureSize) {
        this(width, height, settings, settings.barMode, settings.sized ? settings.size : 0, settings.scale);
    }
    /** Spoutへ送る映像の大きさです。黒帯は付けません。 */
    static CameraGeometry video(int width, int height, CameraSettings settings, CameraVideo video) {
        return new CameraGeometry(width, height, settings, 0, video.sized ? video.size : 0, video.scale);
    }
    /** sizeが0なら画面に対する倍率(percent)で、0以外なら出力の短い辺がsizeになる大きさで求めます。 */
    private CameraGeometry(int width, int height, CameraSettings settings, int barMode, int size, int percent) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("画面サイズが不正です");
        int[] nativeCrop = settings.crop(width, height);
        int photoWidth = Math.max(1, (int) Math.round(nativeCrop[2] * percent / 100.0));
        int photoHeight = Math.max(1, (int) Math.round(nativeCrop[3] * percent / 100.0));
        double ratio = settings.ratio(width, height);
        if (size > 0) {
            photoWidth = (int) Math.round(ratio < 1 ? size : size * ratio);
            photoHeight = (int) Math.round(ratio < 1 ? size / ratio : size);
        }
        if (barMode != 0) {
            int horizontal = barMode == 1 ? 16 : 9, vertical = barMode == 1 ? 9 : 16;
            // サイズ指定では、黒帯を含めた画像の短い辺を指定の大きさにします。
            int units = size > 0 ? size / 9 : (int) Math.ceil(Math.max(photoWidth / (double) horizontal, photoHeight / (double) vertical));
            outputWidth = units * horizontal; outputHeight = units * vertical;
            // 写真の片方の辺を必ずキャンバスの端まで広げ、整数丸めによる四方の細い黒帯を防ぎます。
            if (ratio >= settings.canvasRatio()) {
                photoWidth = outputWidth; photoHeight = Math.min(outputHeight, Math.max(1, (int) Math.round(photoWidth / ratio)));
            } else {
                photoHeight = outputHeight; photoWidth = Math.min(outputWidth, Math.max(1, (int) Math.round(photoHeight * ratio)));
            }
        } else { outputWidth = photoWidth; outputHeight = photoHeight; }
        contentWidth = photoWidth; contentHeight = photoHeight;
        int scaledWidth = Math.max(1, (int) Math.round(width * Math.max(100, percent) / 100.0));
        int scaledHeight = Math.max(1, (int) Math.round(height * Math.max(100, percent) / 100.0));
        if (size > 0) {
            // 構図の範囲が保存する大きさに足りないときだけ、足りるまで画面全体を広げて描きます。
            scaledWidth = width; scaledHeight = height;
            if (width / (double) height > ratio) {
                if (photoHeight > nativeCrop[3]) { scaledHeight = photoHeight; scaledWidth = (int) Math.round(width * (double) photoHeight / height); }
            } else if (photoWidth > nativeCrop[2]) {
                scaledWidth = photoWidth;
                scaledHeight = settings.aspect == 0 && !settings.flipped ? photoHeight : (int) Math.round(height * (double) photoWidth / width);
            }
        }
        renderWidth = scaledWidth; renderHeight = scaledHeight;
        crop = settings.crop(renderWidth, renderHeight);
        contentX = (outputWidth - contentWidth) / 2; contentY = (outputHeight - contentHeight) / 2;
        if (renderWidth > Integer.MAX_VALUE / 4 || outputWidth > (Integer.MAX_VALUE - 1) / 3 || outputHeight <= 0)
            throw new IllegalArgumentException("PNGに保存できる画像サイズを超えています");
    }
    public boolean exceedsRecommended(int textureSize) {
        return renderWidth > textureSize || renderHeight > textureSize || (long) renderWidth * renderHeight > MAX_PIXELS
            || (long) outputWidth * outputHeight > MAX_PIXELS;
    }
}
