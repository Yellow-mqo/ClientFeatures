package jp.yellowmqo.clientfeatures.camera;

// 拡大表示の倍率と位置です。倍率1は写真全体が枠に収まる大きさで、それより小さくはしません。
// 位置は、枠の中央から写真の中央までのずれ(GUIの座標)です。
final class CameraGalleryZoom {
    static final double STEP = 1.25, LIMIT = 16;
    double scale = 1, x, y;

    boolean zoomed() { return scale > 1; }
    void reset() { scale = 1; x = y = 0; }

    /** (cursorX, cursorY)は枠の中央からの位置です。その位置に見えている所を動かさずに拡大・縮小します。 */
    void wheel(int notches, double cursorX, double cursorY) {
        double next = Math.max(1, Math.min(LIMIT, scale * Math.pow(STEP, notches)));
        if (next < 1.001) { reset(); return; }
        double ratio = next / scale;
        x = cursorX - (cursorX - x) * ratio;
        y = cursorY - (cursorY - y) * ratio;
        scale = next;
    }

    /** 写真の端が枠の内側へ入り込まない範囲に位置を収めます。枠より小さい向きは中央に置きます。 */
    void clamp(double imageWidth, double imageHeight, double areaWidth, double areaHeight) {
        double limitX = Math.max(0, (imageWidth * scale - areaWidth) / 2), limitY = Math.max(0, (imageHeight * scale - areaHeight) / 2);
        x = Math.max(-limitX, Math.min(limitX, x));
        y = Math.max(-limitY, Math.min(limitY, y));
    }
}
