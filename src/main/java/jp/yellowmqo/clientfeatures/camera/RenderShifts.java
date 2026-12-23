package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import java.util.List;

/**
 * 描画の間だけ他のMODがエンティティの向きをずらした量を読みます。
 * RTMDistributedは、描画の始め(RenderTickEventのSTART、優先度HIGHEST)に、乗っているプレイヤーの位置と向きを見た目の車両に合わせてずらし、
 * 描画の終わりに戻します。ずらした量は`rtmd.vis.VisualClient`の`shiftedEntities`と`shifts`({x, y, z, 横の向き, 頭の向きも動かすか})に持っています。
 * イベントの順番で前後を測る方法は、同じ優先度のハンドラーの順番が登録順で決まるため使いません。
 */
final class RenderShifts {
    static final String VISUAL_CLIENT = "rtmd.vis.VisualClient";
    private static Field entities, shifts;
    private static boolean resolved;

    private RenderShifts() { }

    /** 今の描画でentityの横の向きがずらされている量(度)です。ずらされていなければ0です。 */
    static double yaw(Object entity) {
        if (entity == null || !resolve()) return 0;
        try {
            List<?> shifted = (List<?>) entities.get(null), amounts = (List<?>) shifts.get(null);
            double total = 0;
            for (int i = 0, size = Math.min(shifted.size(), amounts.size()); i < size; i++) {
                if (shifted.get(i) != entity) continue;
                Object amount = amounts.get(i);
                if (amount instanceof double[] && ((double[]) amount).length > 3) total += ((double[]) amount)[3];
            }
            return total;
        } catch (ReflectiveOperationException | RuntimeException exception) { return 0; }
    }

    private static synchronized boolean resolve() {
        if (resolved) return entities != null;
        resolved = true;
        try {
            Class<?> type = Class.forName(VISUAL_CLIENT, false, RenderShifts.class.getClassLoader());
            Field shiftedField = type.getDeclaredField("shiftedEntities"), shiftField = type.getDeclaredField("shifts");
            shiftedField.setAccessible(true); shiftField.setAccessible(true);
            if (!List.class.isAssignableFrom(shiftedField.getType()) || !List.class.isAssignableFrom(shiftField.getType())) return false;
            entities = shiftedField; shifts = shiftField;
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) { return false; }
    }
}
