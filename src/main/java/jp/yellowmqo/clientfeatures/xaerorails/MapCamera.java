package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import xaero.map.gui.GuiMap;

/** 全画面地図の位置と拡大率です。Xaeroの地図の値を読み、画面と地図の位置を換算して、地図を動かします。 */
final class MapCamera {
    private static Field cameraX, cameraZ, scale;
    /** 画面のピクセルの位置を、地図の位置にします。 */
    static double[] world(double[] camera, int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        return new double[] {(x - mc.displayWidth / 2) / camera[2] + camera[0], (y - mc.displayHeight / 2) / camera[2] + camera[1]};
    }
    static double[] camera(GuiMap map) {
        try {
            if (scale == null) {
                cameraX = ReflectionHelper.findField(GuiMap.class, "cameraX");
                cameraZ = ReflectionHelper.findField(GuiMap.class, "cameraZ");
                scale = ReflectionHelper.findField(GuiMap.class, "scale");
            }
            return new double[] {cameraX.getDouble(map), cameraZ.getDouble(map), scale.getDouble(map)};
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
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
    /** 地図を、その位置を中央にした1倍の表示にします。 */
    static void move(GuiMap map, double x, double z) {
        // 動きの途中の値が残ると位置がずれるため、慣性と拡大の動きも止めます。
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestination");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimZ");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "zoomAnim");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, false, "shouldResetCameraPos");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, 1.0, "userScale");
        ReflectionHelper.setPrivateValue(GuiMap.class, null, 1.0, "destScale");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, x, "cameraX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, z, "cameraZ");
    }
    /** 地図の中央の位置を、画面のピクセルの分だけずらします。慣性の動きは止めます。 */
    static void shift(GuiMap map, double pixelsX, double pixelsZ) {
        double[] camera = camera(map);
        center(map, camera[0] + pixelsX / camera[2], camera[1] + pixelsZ / camera[2]);
    }
    static void center(GuiMap map, double x, double z) {
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestination");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimZ");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, x, "cameraX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, z, "cameraZ");
    }
    /** 左のボタンを押している間の地図の移動と、離した後の慣性を、Xaeroの処理に任せます。 */
    static void hold(GuiMap map, boolean down) {
        ReflectionHelper.<xaero.map.gui.MapMouseButtonPress, GuiMap>getPrivateValue(GuiMap.class, map, "leftMouseButton").isDown = down;
    }
    /** 画面を閉じるとき、押しかけの移動を残さず止めます。 */
    static void drop(GuiMap map) {
        hold(map, false);
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosY");
    }
    /** 次に描くときの拡大率です。拡大・縮小の動きの途中でなければ、今と同じです。 */
    static double nextScale(GuiMap map) {
        double now = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, "userScale"), wanted = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, null, "destScale");
        xaero.map.animation.Animation animation = ReflectionHelper.getPrivateValue(GuiMap.class, map, "zoomAnim");
        return camera(map)[2] * (now == wanted || animation == null ? 1 : animation.getCurrent() / now);
    }
    /** 動きを止めずに、地図の中央の位置をブロック数だけ横へずらします。ドラッグ中は、押した時の位置も揃えます。 */
    static void nudge(GuiMap map, double blocks) {
        if (blocks == 0) return;
        for (String field : new String[] {"cameraX", "mouseDownCameraX"})
            ReflectionHelper.setPrivateValue(GuiMap.class, map, ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, field) + blocks, field);
    }
    /** 拡大率を段階に分け、同じ段階の間は線の太さと名前の配置を変えません。段階の中で一番小さい拡大率で計算するため、重なりは増えません。 */
    static double bucket(double scale) { return bucket(scale, 0); }
    /** stepだけ離れた段階の拡大率です。 */
    static double bucket(double scale, int step) { return Math.pow(2, (Math.floor(Math.log(scale) / Math.log(2) * 4 + 1e-9) + step) / 4); }
    private MapCamera() {}
}
