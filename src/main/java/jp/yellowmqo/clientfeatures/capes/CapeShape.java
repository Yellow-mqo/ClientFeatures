package jp.yellowmqo.clientfeatures.capes;

/**
 * 布の向きから、描画する面を組み立てます。描画のたびに使い回し、配列は作り直しません。
 *
 * <p>節ごとの向きを、描画する段ごとに平均して1本ずつつなぎます。段の長さは常に同じなので、分割数を変えても
 * 全長は変わりません。内側の面 (体の側) を基準の線に置き、厚みは外側へだけ付けます。</p>
 *
 * <p>座標は上端の中央を原点とし、計算はピクセル (1/16ブロック)、結果はブロックの単位です。
 * 面の割り当ては、標準のマント (10x16x1の箱を後ろ向きにしたもの) と同じです。</p>
 */
final class CapeShape {
    static final int WIDTH = 10, HEIGHT = 16, STRIDE = 8;
    private static final double HALF = WIDTH / 2.0, THICKNESS = 1;
    /** 横へ振れたときに、段の横の辺を傾ける割合です。残りは布のずれとして見せます。 */
    private static final double TILT = 0.7;
    private static final int ROWS = CapeSettings.MAX_SEGMENTS + 1;

    /** 節ごとの向きです。CapeMotionが書き込みます。 */
    final double[] pitch = new double[CapeMotion.LINKS + 1], roll = new double[CapeMotion.LINKS + 1];

    /** 段の向きと、段の境目ごとの中央・横の向き・外側の法線・縦の向き・厚みです。 */
    private final double[] sx = new double[ROWS], sy = new double[ROWS], sz = new double[ROWS];
    final double[] x = new double[ROWS], y = new double[ROWS], z = new double[ROWS];
    private final double[] wx = new double[ROWS], wy = new double[ROWS], wz = new double[ROWS];
    private final double[] nx = new double[ROWS], ny = new double[ROWS], nz = new double[ROWS];
    private final double[] tx = new double[ROWS], ty = new double[ROWS], tz = new double[ROWS], thick = new double[ROWS];
    private int segments;

    /** 頂点の列です。1頂点は x, y, z, u, v, 法線x, 法線y, 法線z で、4頂点が1面です。 */
    final float[] vertices = new float[(CapeSettings.MAX_SEGMENTS * 4 + 2) * 4 * STRIDE];
    private int length;

    int segments() { return segments; }
    int vertexCount() { return length / STRIDE; }

    /** 曲がらない1枚の板にします。 */
    void board(double angle) {
        java.util.Arrays.fill(pitch, angle); java.util.Arrays.fill(roll, 0);
        bend(1);
    }

    /** pitchとrollの向きに沿って、指定の段数で曲げます。 */
    void bend(int count) {
        segments = count;
        double size = (double) HEIGHT / count;
        x[0] = y[0] = z[0] = 0;
        for (int i = 0; i < count; i++) {
            double a = mean(pitch, i, count), b = mean(roll, i, count), across = Math.cos(b);
            // 平均した結果が体の背面より前へ出るときは、背面に沿わせます。
            if (z[i] + size * across * Math.sin(a) < 0) a = -Math.asin(Math.min(1, z[i] / (size * across)));
            sx[i] = Math.sin(b); sy[i] = across * Math.cos(a); sz[i] = across * Math.sin(a);
            x[i + 1] = x[i] + sx[i] * size; y[i + 1] = y[i] + sy[i] * size; z[i + 1] = Math.max(0, z[i] + sz[i] * size);
        }
        for (int i = 0; i <= count; i++) edge(i, Math.max(0, i - 1), Math.min(count - 1, i));
        build();
    }
    /** 折れ線で結んだ節の値の、段の中での平均です。 */
    private static double mean(double[] values, int segment, int count) {
        double links = CapeMotion.LINKS;
        return (area(values, (segment + 1) * links / count) - area(values, segment * links / count)) * count / links;
    }
    /** 上端から指定の位置までの、折れ線の面積です。 */
    private static double area(double[] values, double end) {
        double sum = 0;
        for (int i = 0; i < CapeMotion.LINKS && i < end; i++) {
            double part = Math.min(1, end - i);
            sum += part * (values[i] + (values[i + 1] - values[i]) * part / 2);
        }
        return sum;
    }

    /** 段の境目の向きを、上下の段の平均で決めます。 */
    private void edge(int row, int above, int below) {
        double ax = sx[above] + sx[below], ay = sy[above] + sy[below], az = sz[above] + sz[below], size = Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= size; ay /= size; az /= size;
        double plane = Math.sqrt(ay * ay + az * az), sin = 0;
        if (row > 0 && plane > 1.0E-6) {
            sin = Math.sin(TILT * Math.asin(Math.max(-1, Math.min(1, ax))));
            // 横の辺を傾けても、片側の端が体へ入らない範囲に収めます。
            double room = Math.abs(az) / plane * HALF;
            if (Math.abs(sin) * room > z[row]) sin = Math.signum(sin) * z[row] / room;
            wy[row] = -sin * ay / plane; wz[row] = -sin * az / plane;
        } else wy[row] = wz[row] = 0;
        wx[row] = Math.sqrt(1 - sin * sin);
        tx[row] = ax; ty[row] = ay; tz[row] = az;
        // 横の向きと縦の向きの外積が、外側 (静止時は後ろ) の法線です。
        double cx = wy[row] * az - wz[row] * ay, cy = wz[row] * ax - wx[row] * az, cz = wx[row] * ay - wy[row] * ax;
        size = Math.sqrt(cx * cx + cy * cy + cz * cz);
        nx[row] = cx / size; ny[row] = cy / size; nz[row] = cz / size;
        // 折れ目でも段の厚みが細らないよう、折れた角度の半分だけ外側へ延ばします。
        double half = sx[above] * ax + sy[above] * ay + sz[above] * az;
        thick[row] = THICKNESS / Math.max(0.6, half);
    }

    private void build() {
        length = 0;
        int last = segments;
        for (int i = 0; i < last; i++) {
            float top = 1 + (float) HEIGHT * i / last, bottom = 1 + (float) HEIGHT * (i + 1) / last;
            int j = i + 1;
            // 外側 (背中側から見える面)
            side(i, -1, 1, 11, top, 0); side(i, 1, 1, 1, top, 0); side(j, 1, 1, 1, bottom, 0); side(j, -1, 1, 11, bottom, 0);
            // 内側 (体に向く面)
            side(i, 1, 0, 22, top, 1); side(i, -1, 0, 12, top, 1); side(j, -1, 0, 12, bottom, 1); side(j, 1, 0, 22, bottom, 1);
            // 体の右と左の側面
            side(i, -1, 0, 12, top, 2); side(i, -1, 1, 11, top, 2); side(j, -1, 1, 11, bottom, 2); side(j, -1, 0, 12, bottom, 2);
            side(i, 1, 1, 1, top, 3); side(i, 1, 0, 0, top, 3); side(j, 1, 0, 0, bottom, 3); side(j, 1, 1, 1, bottom, 3);
        }
        // 上面は上、底面は下を向きます。
        side(0, -1, 0, 11, 0, 4); side(0, 1, 0, 1, 0, 4); side(0, 1, 1, 1, 1, 4); side(0, -1, 1, 11, 1, 4);
        side(last, -1, 1, 21, 1, 5); side(last, 1, 1, 11, 1, 5); side(last, 1, 0, 11, 0, 5); side(last, -1, 0, 21, 0, 5);
    }
    /** 1頂点を加えます。leftは体の左が1、右が-1です。outerは外側が1、内側が0です。 */
    private void side(int row, int left, int outer, float u, float v, int face) {
        double reach = left * HALF, depth = outer * thick[row], a, b, c;
        put(x[row] + wx[row] * reach + nx[row] * depth, y[row] + wy[row] * reach + ny[row] * depth, z[row] + wz[row] * reach + nz[row] * depth, 1 / 16.0);
        vertices[length++] = u / 64; vertices[length++] = v / 32;
        if (face < 2) { a = nx[row]; b = ny[row]; c = nz[row]; }
        else if (face < 4) { a = wx[row]; b = wy[row]; c = wz[row]; }
        else { a = tx[row]; b = ty[row]; c = tz[row]; }
        put(a, b, c, face == 1 || face == 2 || face == 4 ? -1 : 1);
    }
    private void put(double a, double b, double c, double scale) {
        vertices[length++] = (float) (a * scale); vertices[length++] = (float) (b * scale); vertices[length++] = (float) (c * scale);
    }
}
