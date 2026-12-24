package jp.yellowmqo.clientfeatures.xaerorails;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/** 全画面地図の位置と拡大率の計算です。位置の読み書きは、地図ごとの窓口(MapView)が行います。 */
final class MapCamera {
    /** 画面のピクセルの位置を、地図の位置にします。 */
    static double[] world(double[] camera, int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        return new double[] {(x - mc.displayWidth / 2) / camera[2] + camera[0], (y - mc.displayHeight / 2) / camera[2] + camera[1]};
    }
    /** 点を探す距離(ブロック)です。 */
    static double reach(double pixels, double scale) { return pixels * Math.max(1, guiScale(Minecraft.getMinecraft())) / scale; }
    private static int guiScale(Minecraft mc) { return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor(); }
    static int textScale(Minecraft mc) { int scale = guiScale(mc); return Math.max(1, scale <= 2 ? scale : scale - 1); }
    /**
     * 線・印・名前を別々に整数のピクセルへ丸めると、動かしたときに互いに震えて見えます。
     * 拡大率が変わらない間は地図の位置の方をピクセルに揃え、路線図の全体を一緒に動かします。
     */
    static double[] steady(double[] camera, double previousScale) {
        if (camera[2] != previousScale) return camera;
        return new double[] {Math.round(camera[0] * camera[2]) / camera[2], Math.round(camera[1] * camera[2]) / camera[2], camera[2]};
    }
    /** 拡大率を段階に分け、同じ段階の間は線の太さと名前の配置を変えません。段階の中で一番小さい拡大率で計算するため、重なりは増えません。 */
    static double bucket(double scale) { return bucket(scale, 0); }
    /** stepだけ離れた段階の拡大率です。 */
    static double bucket(double scale, int step) { return Math.pow(2, (Math.floor(Math.log(scale) / Math.log(2) * 4 + 1e-9) + step) / 4); }
    private MapCamera() {}
}
