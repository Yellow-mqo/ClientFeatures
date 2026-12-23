package rtmd.vis;

import java.util.ArrayList;
import java.util.List;

/** テスト用の、RTMDistributed 0.9.0の`VisualClient`の模擬です。描画の間のずらしを持つフィールドだけを本物と同じ名前・型で持ちます。 */
public final class VisualClient {
    private static final List<Object> shiftedEntities = new ArrayList<Object>();
    private static final List<double[]> shifts = new ArrayList<double[]>();

    private VisualClient() { }

    /** shiftEntityと同じく、{x, y, z, 横の向き, 頭の向きも動かすか}を控えます。 */
    public static void shift(Object entity, double yaw) { shiftedEntities.add(entity); shifts.add(new double[] {0.1, 0, -0.2, yaw, 1}); }

    /** frameEndと同じく、控えた分を消します。 */
    public static void clear() { shiftedEntities.clear(); shifts.clear(); }
}
