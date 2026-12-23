package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;

/**
 * ウェイポイントの自由な色です。XaeroWaypointTransformerが差し込んだ呼び出しからも使います。
 * 色はXaeroの色の番号の欄へ、印・RGB・一番近い標準色の番号をまとめて保存します。
 * Xaeroは番号を16で割った余りを使うため、この機能がない環境では一番近い標準色で表示されます。
 */
public final class WaypointColors {
    private static final int MARK = 0x10000000, STANDARD = 16;
    /** Xaeroの標準の16色です。 */
    static final int[] COLORS = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF0000, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    private static Field field;
    private static int form;

    private WaypointColors() {}

    static boolean custom(int color) { return color >>> 28 == 1; }
    /** 標準の色と同じなら、その番号をそのまま使います。 */
    static int encode(int rgb) {
        rgb &= 0xFFFFFF;
        int nearest = 0;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < COLORS.length; i++) {
            long distance = 0;
            for (int shift = 0; shift <= 16; shift += 8) { long each = (rgb >> shift & 255) - (COLORS[i] >> shift & 255); distance += each * each; }
            if (distance < best) { best = distance; nearest = i; }
        }
        return best == 0 ? nearest : MARK | rgb << 4 | nearest;
    }
    static int rgb(int color) { return custom(color) ? color >> 4 & 0xFFFFFF : COLORS[Math.floorMod(color, STANDARD)]; }

    /** 保存と受け渡しで、標準の番号の代わりに自由な色を返します。 */
    public static int raw(Object waypoint, int standard) {
        try {
            if (field == null) field = ReflectionHelper.findField(waypoint.getClass(), "color");
            int color = field.getInt(waypoint);
            return custom(color) ? color : standard;
        } catch (IllegalAccessException | RuntimeException exception) { return standard; }
    }
    /** 描画で、標準の色の代わりに自由な色を返します。 */
    public static int paint(int standard, Object waypoint) {
        int color = raw(waypoint, 0);
        return custom(color) ? 0xFF000000 | rgb(color) : standard;
    }
    /** 受け取った共有の色を、標準の番号へ丸めずに残します。 */
    public static int received(int color, int count) { return custom(color) ? color : color % count; }
    /** 編集画面の色の一覧では、自由な色を先頭の「変更しない」と同じ位置に表示します。編集画面の値は色の番号に1を足したもので、0は「変更しない」です。 */
    public static int listed(int value) { form = value; return custom(value - 1) ? 0 : value; }
    /** 一覧の先頭の表示です。直前のlistedに渡された色を使います。 */
    public static String label(String standard) { return custom(form - 1) ? String.format("自由な色 #%06X", rgb(form - 1)) : standard; }
}
