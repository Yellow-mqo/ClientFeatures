package jp.yellowmqo.clientfeatures.capes;

/** テスト用に、一定の動きをするプレイヤーの代わりをします。速度の単位はブロック/tickです。 */
final class CapeWalker {
    final CapeMotion motion = new CapeMotion(1);
    final CapeShape shape = new CapeShape();
    CapeSettings settings;
    double x, y = 64, z, yaw, distance;
    boolean sneaking, water;

    CapeWalker(CapeSettings settings) { this.settings = settings; still(1); }
    static CapeSettings with(int segments, int gravity, int wind) { return new CapeSettings(true, segments, gravity, wind); }

    /** 前・上・左への速さで進みます。 */
    CapeWalker move(int ticks, double forward, double up, double left) {
        for (int i = 0; i < ticks; i++) {
            double angle = Math.toRadians(yaw);
            x += -Math.sin(angle) * forward + Math.cos(angle) * left; z += Math.cos(angle) * forward + Math.sin(angle) * left; y += up;
            boolean walking = up == 0 && forward != 0; if (walking) distance += forward * 0.6;
            motion.tick(x, y, z, yaw, sneaking, water, distance, walking ? Math.min(0.1, forward) : 0, settings);
        }
        return this;
    }
    CapeWalker still(int ticks) { return move(ticks, 0, 0, 0); }
    CapeShape pose(double partial) { motion.pose((float) partial, settings, shape); return shape; }
    CapeShape pose() { return pose(1); }
    /** 下端の中央の位置です (ピクセル)。 */
    double[] end() { pose(); int n = shape.segments(); return new double[] {shape.x[n], shape.y[n], shape.z[n]}; }
}
