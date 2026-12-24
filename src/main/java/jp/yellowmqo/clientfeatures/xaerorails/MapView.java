package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.Collections;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.RailMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * 路線図を重ねる全画面地図の、共通の窓口です。地図のMODごとの違いは、この窓口の実装(XaeroViewとJourneyView)だけが知っています。
 * 地図の位置はブロック、画面の大きさは画面のピクセルで表します。
 */
abstract class MapView {
    private static final String XAERO = "xaero.map.gui.GuiMap";

    /** 対応する地図ならその窓口を、それ以外の画面ならnullを返します。地図のMODがない環境でも呼べるよう、Xaeroは名前で見分けます。 */
    static MapView of(GuiScreen screen) {
        if (screen == null) return null;
        if (screen.getClass().getName().equals(XAERO)) return new XaeroView(screen);
        return JourneyLink.ready() && JourneyLink.isMap(screen) ? JourneyLink.view(screen) : null;
    }
    abstract GuiScreen screen();
    /** 表示の設定を分ける、地図のMODです。 */
    abstract RailMap.Target target();
    /** 中央の位置のx・zと、1ブロックの大きさ(ピクセル)です。 */
    abstract double[] camera();
    /** 地図を、その位置を中央にした1倍の表示にします。 */
    abstract void move(double x, double z);
    /** 拡大率を変えずに、中央の位置を変えます。 */
    abstract void center(double x, double z);
    /** 地図の中央の位置を、画面のピクセルの分だけずらします。 */
    final void shift(double pixelsX, double pixelsZ) {
        double[] camera = camera();
        center(camera[0] + pixelsX / camera[2], camera[1] + pixelsZ / camera[2]);
    }
    /** 左のボタンを押している間、カーソルに合わせて地図を動かします。 */
    abstract void hold(boolean down);
    /** 画面を閉じるとき、押しかけの移動を残さず止めます。 */
    abstract void drop();
    /** 次に描くときの拡大率です。拡大・縮小の動きの途中でなければ、今と同じです。 */
    abstract double nextScale();
    /** 動きを止めずに、地図の中央の位置をブロック数だけ横へずらします。 */
    abstract void nudge(double blocks);
    /** 地図の上で回したホイールを渡します。 */
    abstract void wheel(int amount);
    /** ほかの画面の背景として描く間だけ、地図が自分で描くボタンや文字を隠します。 */
    abstract void quiet(boolean value);
    /** 地図の左下に、こちらのアイコンを並べているかどうかです。 */
    abstract boolean icons();
    /** カーソルの下が地図で、ボタンやメニューに隠れていないかどうかです。 */
    abstract boolean reachable();
    /** 路線図に合う印で、ウェイポイントを描くかどうかです。 */
    abstract boolean marksWaypoints();
    /** 描く範囲の大きさ(ピクセル)です。中央が地図の中央の位置になります。 */
    int width() { return Minecraft.getMinecraft().displayWidth; }
    int height() { return Minecraft.getMinecraft().displayHeight; }
    /** 線・印・文字の大きさの倍率です。 */
    int text() { return MapCamera.textScale(Minecraft.getMinecraft()); }
    /** 線や印の倍率に対する、名前の文字の倍率です。 */
    double names() { return 1; }
    /** ミニマップかどうかです。操作を受け付けず、背景と線路は先に描き終えています。 */
    boolean mini() { return false; }
    /** 描く先が地図の地で埋まっていて、文字を重ねても濃さを変えなくてよいかどうかです。 */
    boolean solid() { return false; }
    /** 地図を回して描いている角度です。名前は、その分だけ戻して水平に描きます。 */
    double turn() { return 0; }
    /** 今のワールドと次元の、表示しているウェイポイントです。 */
    List<RouteWaypoints.Point> waypoints() { return Collections.emptyList(); }
}
