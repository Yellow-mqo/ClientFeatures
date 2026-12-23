package jp.yellowmqo.clientfeatures.camera;

import java.util.Properties;

// Spoutへ送る映像の大きさです。配信・録画の途中で変わらないよう、撮影設定のプリセットから独立させます。
final class CameraVideo {
    private static final String KEY = "camera.video.";
    /** 0.21.0の「Spoutの画質」の保存値です。画面と同じ(0)以外は、同じ大きさのサイズ指定として読み込みます。 */
    static final String LEGACY_QUALITY_KEY = "camera.experimental.spoutQuality";
    static final int[] SIZES = {720, 1080, 1440, 2160};
    /** trueなら構図の短い辺をsizeにし、falseなら画面に対する倍率(%)にします。 */
    boolean sized;
    int size = 1080, scale = 100;

    void write(Properties p) {
        p.setProperty(KEY + "sized", "" + sized); p.setProperty(KEY + "size", "" + size); p.setProperty(KEY + "scale", "" + scale);
    }
    static CameraVideo read(Properties p) {
        CameraVideo result = new CameraVideo();
        int legacy = CameraSettings.choice(p, LEGACY_QUALITY_KEY, SIZES, 0);
        result.sized = Boolean.parseBoolean(p.getProperty(KEY + "sized", Boolean.toString(legacy != 0)));
        result.size = CameraSettings.choice(p, KEY + "size", SIZES, legacy == 0 ? 1080 : legacy);
        result.scale = CameraSettings.choice(p, KEY + "scale", CameraSettings.SCALES, 100);
        return result;
    }
}
