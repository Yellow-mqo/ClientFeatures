package jp.yellowmqo.clientfeatures.rtm;


/** オフセット画面のハンドルに使う、行列と回転、画面上の距離の計算です。 */
final class RtmOffsetMath {
    /** RTMはRoll・Pitch・Yawの順に、それぞれZ・X・Y軸まわりで回します。 */
    static final int[] ROTATION_AXIS = {-1, -1, -1, 2, 0, 1};

    /** 球の手前側とみなす範囲の余裕(半径に対する割合)です。正面から見るリングが数値の誤差で欠けないようにします。 */
    static final float FRONT_MARGIN = 1.0E-3F;

    /** 列優先の4x4のアフィン変換mの逆変換で、点を戻します。 */
    static double[] inverseAffine(float[] m, float[] point) {
        double[][] inverse = inverse(rotationPart(m));
        if (inverse == null) return null;
        double[] p = {point[0] - m[12], point[1] - m[13], point[2] - m[14]};
        double[] result = new double[3];
        for (int row = 0; row < 3; row++) for (int k = 0; k < 3; k++) result[row] += inverse[row][k] * p[k];
        return result;
    }

    /** 列優先の4x4行列でベクトルを変換します。 */
    static float[] transform(float[] m, int base, float x, float y, float z, float w) {
        return new float[] {
            m[base] * x + m[base + 4] * y + m[base + 8] * z + m[base + 12] * w,
            m[base + 1] * x + m[base + 5] * y + m[base + 9] * z + m[base + 13] * w,
            m[base + 2] * x + m[base + 6] * y + m[base + 10] * z + m[base + 14] * w,
            m[base + 3] * x + m[base + 7] * y + m[base + 11] * z + m[base + 15] * w};
    }

    /** 視点座標の点をGUI座標へ変換します。カメラの後ろにある場合はnullです。 */
    static float[] project(float[] projectionMatrix, float[] eye, int width, int height) {
        float[] clip = transform(projectionMatrix, 0, eye[0], eye[1], eye[2], 1);
        if (clip[3] <= 1.0E-4F) return null;
        return new float[] {(clip[0] / clip[3] + 1) / 2 * width, (1 - clip[1] / clip[3]) / 2 * height};
    }

    /** glRotatefと同じく、列優先の4x4行列mの後ろにaxis軸まわりの回転(度)を掛けます。 */
    static float[] rotate(float[] m, int axis, double degrees) {
        double[][] r = axisRotation(axis, Math.toRadians(degrees));
        float[] result = m.clone();
        for (int column = 0; column < 3; column++) for (int row = 0; row < 4; row++) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += m[k * 4 + row] * r[k][column];
            result[column * 4 + row] = (float) sum;
        }
        return result;
    }

    /** 列優先の4x4行列の左上3x3を、行・列の順の配列で返します。 */
    static double[][] rotationPart(float[] m) {
        double[][] r = new double[3][3];
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) r[row][column] = m[column * 4 + row];
        return r;
    }

    static double[][] inverse(double[][] m) {
        double a = m[0][0], b = m[0][1], c = m[0][2], d = m[1][0], e = m[1][1], f = m[1][2], g = m[2][0], h = m[2][1], i = m[2][2];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (Math.abs(det) < 1.0E-12) return null;
        return new double[][] {
            {(e * i - f * h) / det, (c * h - b * i) / det, (b * f - c * e) / det},
            {(f * g - d * i) / det, (a * i - c * g) / det, (c * d - a * f) / det},
            {(d * h - e * g) / det, (b * g - a * h) / det, (a * e - b * d) / det}};
    }

    static double[][] multiply(double[][] a, double[][] b) {
        double[][] result = new double[3][3];
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++)
            for (int k = 0; k < 3; k++) result[row][column] += a[row][k] * b[k][column];
        return result;
    }

    /** axis軸(0: X、1: Y、2: Z)まわりの右手系の回転行列です。 */
    static double[][] axisRotation(int axis, double radians) {
        double c = Math.cos(radians), s = Math.sin(radians);
        if (axis == 0) return new double[][] {{1, 0, 0}, {0, c, -s}, {0, s, c}};
        if (axis == 1) return new double[][] {{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
        return new double[][] {{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    /** RTMと同じ順(Z→X→Y)に実際の角度(ラジアン)で回した行列です。 */
    static double[][] eulerRotation(double roll, double pitch, double yaw) {
        return multiply(multiply(axisRotation(2, roll), axisRotation(0, pitch)), axisRotation(1, yaw));
    }

    /**
     * 回転行列を、RTMと同じ順(Z→X→Y)の実際の角度(ラジアン)に分けます。
     * 同じ回転になる2通りの角度のうち、previousに近い方を選び、各角度もpreviousから360度の倍数だけずらして近づけます。
     * Yawを使わないモデルは、Roll・Pitchだけで最も近い回転にします。
     */
    static double[] decompose(double[][] t, double[] previous, boolean yaw) {
        double[] first, second;
        if (!yaw) {
            double roll = Math.atan2(t[1][0], t[0][0]), pitch = Math.atan2(t[2][1], t[2][2]);
            first = new double[] {roll, pitch, 0};
            second = first;
        } else {
            double pitch = Math.asin(Math.max(-1, Math.min(1, t[2][1]))), cos = Math.cos(pitch);
            if (Math.abs(cos) > 1.0E-5) {
                double roll = Math.atan2(-t[0][1], t[1][1]), turn = Math.atan2(-t[2][0], t[2][2]);
                first = new double[] {roll, pitch, turn};
                second = new double[] {roll + Math.PI, Math.PI - pitch, turn + Math.PI};
            } else {
                // 真上・真下を向くとRollとYawが同じ回りになるため、Yawは前の値のままにします。
                double turn = previous[2];
                double roll = Math.atan2(t[1][0], t[0][0]) - Math.signum(t[2][1]) * turn;
                first = second = new double[] {roll, pitch, turn};
            }
        }
        double[] a = near(first, previous), b = near(second, previous);
        return distance(a, previous) <= distance(b, previous) ? a : b;
    }

    private static double[] near(double[] angles, double[] previous) {
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) result[i] = previous[i] + wrap(angles[i] - previous[i]);
        return result;
    }

    private static double distance(double[] a, double[] b) {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
    }

    /**
     * 回転を掛ける直前と直後の座標系から、入力値に対して実際にどちら向きへ回ったかを調べます。
     * 天井に付けた機械のように、RTMが値の符号を反転して使う場合は-1です。判定できない場合は0です。
     */
    static int rotationSign(float[] before, float[] after, int axis, float degrees) {
        if (before == null || after == null) return 0;
        double sin = Math.sin(Math.toRadians(degrees));
        if (Math.abs(sin) < Math.sin(Math.toRadians(0.5))) return 0;
        double[][] inverse = inverse(rotationPart(before)), next = rotationPart(after);
        if (inverse == null) return 0;
        int b = (axis + 1) % 3, c = (axis + 2) % 3;
        // 直後の座標系が、直前の座標系をaxis軸まわりに回しただけのものか確かめます。
        // 碍子のように、回転の後に取り付けの向きの回転を続けて掛ける描画では、直後の座標系が別の軸にも回っていて向きを判定できません。
        double axisLength = 0, axisComponent = 0;
        for (int row = 0; row < 3; row++) {
            double component = 0;
            for (int k = 0; k < 3; k++) component += inverse[row][k] * next[k][axis];
            axisLength += component * component;
            if (row == axis) axisComponent = component;
        }
        if (axisLength < 1.0E-12 || axisComponent / Math.sqrt(axisLength) < 0.999) return 0;
        // 直前の座標系で見たb軸の行き先のc成分が、回転角のsinに比例します。
        double cComponent = 0;
        for (int k = 0; k < 3; k++) cComponent += inverse[c][k] * next[k][b];
        if (Math.abs(cComponent) < 1.0E-5) return 0;
        return cComponent * sin > 0 ? 1 : -1;
    }

    /** 画面上で一定の長さに見えるよう、視点からの距離に合わせた長さ(その座標系のaxis方向の単位)を求めます。 */
    static float handleLength(float[] projectionMatrix, float[] frame, float[] origin, int axis) {
        float[] eye = transform(frame, 0, origin[0], origin[1], origin[2], 1);
        float distance = (float) Math.sqrt(eye[0] * eye[0] + eye[1] * eye[1] + eye[2] * eye[2]);
        // 投影行列の縦の倍率(1/tan(視野角/2))から、画面の高さに対する割合を世界の長さへ直します。
        float worldLength = RtmOffsetLayout.HANDLE_SCREEN * 2 * Math.max(distance, 0.5F) / Math.max(projectionMatrix[5], 0.01F);
        float axisScale = (float) Math.sqrt(frame[axis * 4] * frame[axis * 4]
            + frame[1 + axis * 4] * frame[1 + axis * 4] + frame[2 + axis * 4] * frame[2 + axis * 4]);
        return worldLength / Math.max(axisScale, 1.0E-4F);
    }

    /** リング上の点です。axisまわりの正の回転で、tが増える向きに進みます。 */
    static float[] ringPoint(int axis, float radius, double t) {
        float[] point = new float[3];
        point[(axis + 1) % 3] = (float) Math.cos(t) * radius;
        point[(axis + 2) % 3] = (float) Math.sin(t) * radius;
        return point;
    }

    /**
     * 3つのリングをまとめた座標系です。RTMの回転を掛け終えた向き(モデルの今の向き)で、
     * リングは常に互いに直角のまま、モデルと一緒に回ります。
     */
    static float[] ringFrame(float[][] frames, float[] values, int[] signs) {
        float[] frame = frames[RtmOffsetProbe.PROBE_ROLL];
        if (frame == null) return null;
        for (int i = 0; i < 3; i++) if (frames[RtmOffsetProbe.PROBE_ROLL + i] != null) frame = rotate(frame, ROTATION_AXIS[RtmOffsetValues.ROLL + i], signs[i] * values[RtmOffsetValues.ROLL + i]);
        return frame;
    }

    /**
     * 手前の半分の境目を、リングが画面上で一番膨らんで見える所(中心から最も離れる点)へずらします。
     * 透視投影では、球の中心を通る面で切ると、膨らみの頂点より手前で途切れて見えるためです。
     * 戻り値は、見える所が正・見えない所が負で、0になる位置が境目です(区間の数を単位とした境目までの距離)。
     * 正面から見るリング(画面上でほぼ円)や、境目が2か所でない場合は元のままにします。
     */
    static float[] bulgeFront(float[] front, float[][] points, float[] center) {
        int n = front.length - 1;
        if (center == null || n < 8) return front;
        double[] d = new double[n];
        double max = 0, min = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (points[i] == null) return front;
            d[i] = Math.hypot(points[i][0] - center[0], points[i][1] - center[1]);
            max = Math.max(max, d[i]); min = Math.min(min, d[i]);
        }
        if (max - min < max * 0.01) return front;
        double enter = Double.NaN, exit = Double.NaN;
        int crossings = 0;
        for (int i = 0; i < n; i++) {
            float a = front[i], b = front[(i + 1) % n];
            if ((a >= 0) == (b >= 0)) continue;
            crossings++;
            double at = bulge(d, (int) Math.round(i + a / (double) (a - b)), n / 8);
            if (b >= 0) enter = at; else exit = at;
        }
        if (crossings != 2 || Double.isNaN(enter) || Double.isNaN(exit)) return front;
        double length = mod(exit - enter, n);
        float[] result = new float[n + 1];
        for (int i = 0; i < n; i++) {
            double s = mod(i - enter, n);
            result[i] = (float) (s <= length ? Math.min(s, length - s) : -Math.min(s - length, n - s));
        }
        result[n] = result[0];
        return result;
    }

    /** startの前後range区間で、dが最大になる位置(放物線で補間した区間番号)です。 */
    private static double bulge(double[] d, int start, int range) {
        int n = d.length, best = start;
        for (int k = start - range; k <= start + range; k++) if (d[(int) mod(k, n)] > d[(int) mod(best, n)]) best = k;
        double before = d[(int) mod(best - 1, n)], here = d[(int) mod(best, n)], after = d[(int) mod(best + 1, n)];
        double curve = before - 2 * here + after;
        double shift = curve < -1.0E-9 ? Math.max(-0.5, Math.min(0.5, 0.5 * (before - after) / curve)) : 0;
        return mod(best + shift, n);
    }

    private static double mod(double value, int n) { return ((value % n) + n) % n; }

    /** 座標系の3つの軸を、視点座標の軸axis(単位ベクトル)まわりにradiansだけ回します。 */
    static float[] turned(float[] frame, float[] axis, float radians) {
        double[][] r = axisAngle(new double[] {axis[0], axis[1], axis[2]}, radians);
        float[] result = frame.clone();
        for (int column = 0; column < 3; column++) for (int row = 0; row < 3; row++) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += r[row][k] * frame[column * 4 + k];
            result[column * 4 + row] = (float) sum;
        }
        return result;
    }

    /** ワールドの軸を視点座標で表した座標系です(カメラの行列の回転部分)。行列が無い場合は視点の軸のままです。 */
    static float[] worldFrame(float[] view) {
        float[] frame = new float[16];
        if (view != null) for (int column = 0; column < 3; column++) for (int row = 0; row < 3; row++) frame[column * 4 + row] = view[column * 4 + row];
        else { frame[0] = 1; frame[5] = 1; frame[10] = 1; }
        frame[15] = 1;
        return frame;
    }

    /** 列優先の4x4行列のaxis列(その座標系の軸の向き)を、長さ1にして返します。 */
    static float[] unitColumn(float[] m, int axis) {
        float[] v = {m[axis * 4], m[axis * 4 + 1], m[axis * 4 + 2]};
        float length = (float) Math.sqrt(dot(v, v));
        if (length < 1.0E-6F) return v;
        return new float[] {v[0] / length, v[1] / length, v[2] / length};
    }

    static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    static float[] along(float[] point, float[] direction, float length) {
        return new float[] {point[0] + direction[0] * length, point[1] + direction[1] * length, point[2] + direction[2] * length};
    }

    /** 画面上で一定の長さに見える、視点座標(ワールドと同じ縮尺)での矢印の長さです。 */
    static float worldLength(float[] projectionMatrix, float[] eye) {
        float distance = (float) Math.sqrt(eye[0] * eye[0] + eye[1] * eye[1] + eye[2] * eye[2]);
        return RtmOffsetLayout.HANDLE_SCREEN * 2 * Math.max(distance, 0.5F) / Math.max(projectionMatrix[5], 0.01F);
    }

    /**
     * 矢印の向き(視点座標の単位ベクトル)にdistanceブロック動かしたときの、オフセットの値の変化量です。
     * オフセットは回転を掛ける前の座標系で読まれるため、その座標系へ戻します。
     */
    static float[] offsetDelta(float[] offsetFrame, float[] direction, float distance) {
        float[] moved = {direction[0] * distance, direction[1] * distance, direction[2] * distance};
        if (offsetFrame == null) return moved;
        double[][] inverse = inverse(rotationPart(offsetFrame));
        if (inverse == null) return new float[3];
        float[] result = new float[3];
        for (int row = 0; row < 3; row++) result[row] = (float) (inverse[row][0] * moved[0] + inverse[row][1] * moved[1] + inverse[row][2] * moved[2]);
        return result;
    }

    /** 単位ベクトルaxisまわりの右手系の回転行列です(axisRotationを任意の軸に広げたもの)。 */
    static double[][] axisAngle(double[] axis, double radians) {
        double c = Math.cos(radians), s = Math.sin(radians), t = 1 - c, x = axis[0], y = axis[1], z = axis[2];
        return new double[][] {
            {c + t * x * x, t * x * y - s * z, t * x * z + s * y},
            {t * x * y + s * z, c + t * y * y, t * y * z - s * x},
            {t * x * z - s * y, t * y * z + s * x, c + t * z * z}};
    }

    /** リングが画面上で時計回り(GUI座標の角度が増える向き)に進むなら1、逆なら-1、ほぼ真横から見ている場合は0です。 */
    static int orientation(float[] center, float[] a, float[] b) {
        if (center == null || a == null || b == null) return 0;
        float ax = a[0] - center[0], ay = a[1] - center[1], bx = b[0] - center[0], by = b[1] - center[1];
        double cross = ax * by - ay * bx, lengths = Math.hypot(ax, ay) * Math.hypot(bx, by);
        if (lengths < 1.0E-6 || Math.abs(cross) / lengths < 0.25 * Math.sin(Math.PI * 2 / RtmOffsetLayout.RING_SEGMENTS)) return 0;
        return cross > 0 ? 1 : -1;
    }

    /** 線分abから点pまでの距離です。 */
    static float distance(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, length = dx * dx + dy * dy;
        float t = length == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / length));
        float cx = ax + t * dx - px, cy = ay + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }

    /** 矢印の画面上の向きの単位ベクトルです。 */
    static float[] dragDirection(float[] origin, float[] tip) {
        float dx = tip[0] - origin[0], dy = tip[1] - origin[1], length = (float) Math.hypot(dx, dy);
        return length < 1.0E-4F ? new float[2] : new float[] {dx / length, dy / length};
    }

    /** マウスの移動量のうち矢印の向きの成分を、1 GUI pxあたりrateブロックの割合で移動量にします。 */
    static float arrowDelta(float[] direction, float dx, float dy, float rate) {
        return (dx * direction[0] + dy * direction[1]) * rate;
    }

    /** つかんだ点からのマウスの移動量を、軸の向きに投影したオフセットの変化量です。 */
    static float axisDelta(float[] vector, float dx, float dy) {
        float length = vector[0] * vector[0] + vector[1] * vector[1];
        return length < 1.0E-6F ? 0 : (dx * vector[0] + dy * vector[1]) / length;
    }

    /**
     * 区間iのうち、球のカメラ側の半分にある部分の両端です(pointsはfrontと同じ並び)。見えない区間はnullです。
     * 境目をまたぐ区間は、境目の位置で切ります。
     */
    static float[][] visibleSegment(float[][] points, float[] front, int i) {
        if (points == null || points[i] == null || points[i + 1] == null) return null;
        float f0 = front == null ? 0 : front[i], f1 = front == null ? 0 : front[i + 1];
        if (f0 < 0 && f1 < 0) return null;
        if (f0 >= 0 && f1 >= 0) return new float[][] {points[i], points[i + 1]};
        float t = f0 / (f0 - f1);
        float[] cut = lerp(points[i], points[i + 1], t);
        return f0 >= 0 ? new float[][] {points[i], cut} : new float[][] {cut, points[i + 1]};
    }

    private static float[] lerp(float[] a, float[] b, float t) {
        float[] result = new float[a.length];
        for (int k = 0; k < a.length; k++) result[k] = a[k] + (b[k] - a[k]) * t;
        return result;
    }

    static float wrap(float radians) { return (float) wrap((double) radians); }

    static double wrap(double radians) {
        while (radians > Math.PI) radians -= Math.PI * 2;
        while (radians <= -Math.PI) radians += Math.PI * 2;
        return radians;
    }

    private RtmOffsetMath() {}
}
