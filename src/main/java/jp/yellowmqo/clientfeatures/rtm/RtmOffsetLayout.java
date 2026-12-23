package jp.yellowmqo.clientfeatures.rtm;


/** オフセット画面のハンドルの画面上の位置と、カーソルの下にあるハンドルを求めます。 */
final class RtmOffsetLayout {
    /** 矢印の長さ(画面の高さに対する割合)、リングの半径(矢印に対する倍率)と帯の幅(半径に対する割合)です。 */
    static final float HANDLE_SCREEN = 0.12F, RING_RATIO = 1.35F, RING_WIDTH = 0.08F;

    /** つかめる範囲と、大きさの四角の半分の大きさ(GUI座標)です。 */
    static final float GRAB_DISTANCE = 6, SQUARE = 4;

    static final int RING_SEGMENTS = 64, CONE_SIDES = 12;

    /** 何も描いていないリングの重なりの優先順です。後ほど上に描き、つかむときも上のリングを優先します。 */
    static final int[] RING_ORDER = {RtmOffsetValues.ROLL, RtmOffsetValues.PITCH, RtmOffsetValues.YAW};

    static void updateScreen(RtmOffsetState state, float[] projectionMatrix, float[][] frames, int[] order, float[] values, int width, int height) {
        float[] offsetFrame = frames[RtmOffsetProbe.PROBE_OFFSET];
        state.offsetFrame = offsetFrame;
        state.shownValues = values.clone();
        state.projection = projectionMatrix;
        // 回転の向き: 各回転を掛ける直前と直後の座標系を、記録した順番が正しい場合だけ比べます。
        for (int i = 0; i < 3; i++) {
            int kind = RtmOffsetProbe.PROBE_ROLL + i;
            state.rotates[i] = frames[kind] != null;
            float[] after = frames[kind + 1];
            if (after == null || order[kind + 1] < order[kind]) continue;
            int sign = RtmOffsetMath.rotationSign(frames[kind], after, RtmOffsetMath.ROTATION_AXIS[RtmOffsetValues.ROLL + i], values[RtmOffsetValues.ROLL + i]);
            if (sign != 0) state.signs[i] = sign;
        }
        float[] modelFrame = RtmOffsetMath.ringFrame(frames, values, state.signs);
        float[] originEye = RtmOffsetMath.transform(offsetFrame, 0, values[0], values[1], values[2], 1);
        state.screenOrigin = RtmOffsetMath.project(projectionMatrix, originEye, width, height);
        // 矢印は、ワールドの軸かモデルの今の向き(回転を掛け終えた座標系)に合わせます。
        float[] axesFrame = RtmOffsetHandles.worldMove ? RtmOffsetMath.worldFrame(state.view) : modelFrame != null ? modelFrame : offsetFrame;
        for (int axis = 0; axis < 3; axis++) state.moveAxes[axis] = RtmOffsetMath.unitColumn(axesFrame, axis);
        float length = RtmOffsetMath.worldLength(projectionMatrix, originEye);
        state.blocksPerPixel = length / (HANDLE_SCREEN * height);
        for (int axis = 0; axis < 3; axis++) {
            state.handleLengths[axis] = length;
            float[] direction = state.moveAxes[axis], u = state.moveAxes[(axis + 1) % 3], v = state.moveAxes[(axis + 2) % 3];
            state.screenAxes[axis] = RtmOffsetMath.project(projectionMatrix, RtmOffsetMath.along(originEye, direction, length), width, height);
            // 矢印の先端の円すいを、先端と底面の円周の点で持ちます。
            float[][] cone = new float[CONE_SIDES + 2][];
            cone[0] = RtmOffsetMath.project(projectionMatrix, RtmOffsetMath.along(originEye, direction, length * 1.22F), width, height);
            float[] base = RtmOffsetMath.along(originEye, direction, length);
            for (int i = 0; i <= CONE_SIDES; i++) {
                double angle = Math.PI * 2 * i / CONE_SIDES;
                float[] point = RtmOffsetMath.along(RtmOffsetMath.along(base, u, (float) Math.cos(angle) * length * 0.07F), v, (float) Math.sin(angle) * length * 0.07F);
                cone[i + 1] = RtmOffsetMath.project(projectionMatrix, point, width, height);
            }
            state.cones[axis] = cone;
        }
        state.ringCenter = null;
        state.ringWorld = false;
        state.rotationBase = frames[RtmOffsetProbe.PROBE_ROLL];
        for (int ring = RtmOffsetValues.ROLL; ring <= RtmOffsetValues.YAW; ring++) state.ringPoints[ring] = null;
        if (modelFrame == null) return;
        float[] frame = modelFrame;
        // ワールドの軸のリングは、Roll・Pitch・Yawをすべて使うモデルだけに出します。どの向きの回転も3つの値で表せるためです。
        if (RtmOffsetHandles.worldTurn && state.rotates[0] && state.rotates[1] && state.rotates[2]) {
            frame = RtmOffsetMath.worldFrame(state.view);
            // 回している間は、リングもモデルと一緒に回します。手を離すとワールドの軸の向きに戻ります。
            if (state.dragging >= RtmOffsetValues.ROLL && state.dragging <= RtmOffsetValues.YAW && state.turnAxisEye != null && state.turnRadians != 0)
                frame = RtmOffsetMath.turned(frame, state.turnAxisEye, state.turnRadians);
            frame[12] = modelFrame[12]; frame[13] = modelFrame[13]; frame[14] = modelFrame[14];
            state.ringWorld = true;
        }
        float[] centerEye = RtmOffsetMath.transform(frame, 0, 0, 0, 0, 1);
        state.ringCenter = RtmOffsetMath.project(projectionMatrix, centerEye, width, height);
        // 3つのリングは同じ半径で、ひとつの球を囲む形にします。
        float radius = RING_RATIO * RtmOffsetMath.handleLength(projectionMatrix, frame, new float[3], 0);
        float centerDistance = (float) Math.sqrt(RtmOffsetMath.dot(centerEye, centerEye));
        for (int ring = RtmOffsetValues.ROLL; ring <= RtmOffsetValues.YAW; ring++) {
            // 描画で読まれない回転値(信号のYawなど)は見た目に影響しないため、リングを出しません。
            if (!state.ringWorld && !state.rotates[ring - RtmOffsetValues.ROLL]) continue;
            int axis = RtmOffsetMath.ROTATION_AXIS[ring];
            state.ringAxisEye[ring] = RtmOffsetMath.unitColumn(frame, axis);
            // 帯は回転軸の向きに幅を持たせます(紙の帯を輪にした形)。
            float halfWidth = radius * RING_WIDTH / 2;
            float[][] points = new float[RING_SEGMENTS + 1][], edgeA = new float[RING_SEGMENTS + 1][], edgeB = new float[RING_SEGMENTS + 1][];
            float[][] eye = new float[RING_SEGMENTS + 1][], eyeA = new float[RING_SEGMENTS + 1][], eyeB = new float[RING_SEGMENTS + 1][];
            float[] front = new float[RING_SEGMENTS + 1];
            float ringRadius = 0;
            for (int i = 0; i <= RING_SEGMENTS; i++) {
                float[] point = RtmOffsetMath.ringPoint(axis, radius, Math.PI * 2 * i / RING_SEGMENTS);
                eye[i] = RtmOffsetMath.transform(frame, 0, point[0], point[1], point[2], 1);
                float[] fromCenter = {eye[i][0] - centerEye[0], eye[i][1] - centerEye[1], eye[i][2] - centerEye[2]};
                ringRadius = Math.max(ringRadius, (float) Math.sqrt(RtmOffsetMath.dot(fromCenter, fromCenter)));
                // 中心からカメラへ向かう向きの成分です。負なら、リングが囲む球のカメラから見えない側です。
                front[i] = centerDistance < 1.0E-6F ? 0 : -RtmOffsetMath.dot(fromCenter, centerEye) / centerDistance;
                points[i] = RtmOffsetMath.project(projectionMatrix, eye[i], width, height);
                point[axis] = halfWidth;
                eyeA[i] = RtmOffsetMath.transform(frame, 0, point[0], point[1], point[2], 1);
                edgeA[i] = RtmOffsetMath.project(projectionMatrix, eyeA[i], width, height);
                point[axis] = -halfWidth;
                eyeB[i] = RtmOffsetMath.transform(frame, 0, point[0], point[1], point[2], 1);
                edgeB[i] = RtmOffsetMath.project(projectionMatrix, eyeB[i], width, height);
            }
            for (int i = 0; i <= RING_SEGMENTS; i++) front[i] += ringRadius * RtmOffsetMath.FRONT_MARGIN;
            front = RtmOffsetMath.bulgeFront(front, points, state.ringCenter);
            state.ringEye[ring] = eye;
            state.ringEyeA[ring] = eyeA;
            state.ringEyeB[ring] = eyeB;
            state.ringFront[ring] = front;
            state.ringPoints[ring] = points;
            state.ringEdgeA[ring] = edgeA;
            state.ringEdgeB[ring] = edgeB;
            state.ringOrientation[ring] = RtmOffsetMath.orientation(state.ringCenter, points[0], points[1]);
        }
    }

    /** 選んでいる種類のハンドルのうち、つかめるものを返します。 */
    static int hit(RtmOffsetState state, float mx, float my) {
        float[] origin = state.screenOrigin;
        if (state.mode == RtmOffsetHandles.MODE_SCALE) {
            return origin != null && Math.abs(mx - origin[0]) <= SQUARE + 2 && Math.abs(my - origin[1]) <= SQUARE + 2 ? RtmOffsetValues.SCALE : -1;
        }
        if (state.mode == RtmOffsetHandles.MODE_POSITION) return hitArrow(origin, state.screenAxes, mx, my);
        int[] order = ringOrder(state);
        int best = -1;
        float bestDistance = GRAB_DISTANCE;
        // 上に描くリングから調べます。帯の上にあれば、描いた見た目どおりそのリングをつかみます。
        for (int k = order.length - 1; k >= 0; k--) {
            int ring = order[k], segment = nearestSegment(state, ring, mx, my);
            if (segment < 0) continue;
            float[][] piece = RtmOffsetMath.visibleSegment(state.ringPoints[ring], state.ringFront[ring], segment);
            float distance = RtmOffsetMath.distance(mx, my, piece[0][0], piece[0][1], piece[1][0], piece[1][1]);
            if (distance <= bandHalfWidth(state, ring, segment) + 1) return ring;
            if (distance < bestDistance) { best = ring; bestDistance = distance; }
        }
        return best;
    }

    /** リングを描く順です。つかんでいる(またはカーソルを合わせた)リングを最後に描き、重なる所で上に見せます。 */
    static int[] ringOrder(RtmOffsetState state) {
        int active = state.dragging >= RtmOffsetValues.ROLL && state.dragging <= RtmOffsetValues.YAW ? state.dragging
            : state.dragging < 0 && state.hover >= RtmOffsetValues.ROLL && state.hover <= RtmOffsetValues.YAW ? state.hover : -1;
        int[] order = new int[RING_ORDER.length];
        int n = 0;
        for (int ring : RING_ORDER) if (ring != active) order[n++] = ring;
        if (active >= 0) order[n++] = active;
        return java.util.Arrays.copyOf(order, n);
    }

    /** 区間segmentの帯の、画面上での幅の半分です。 */
    private static float bandHalfWidth(RtmOffsetState state, int ring, int segment) {
        float[] a = state.ringEdgeA[ring][segment], b = state.ringEdgeB[ring][segment];
        if (a == null || b == null) return 0;
        return (float) Math.hypot(a[0] - b[0], a[1] - b[1]) / 2;
    }

    /** カメラ側に見えている区間のうち、マウスに最も近いものです。 */
    static int nearestSegment(RtmOffsetState state, int ring, float mx, float my) {
        float[][] points = state.ringPoints[ring];
        if (points == null || state.ringCenter == null) return -1;
        int best = -1;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float[][] piece = RtmOffsetMath.visibleSegment(points, state.ringFront[ring], i);
            if (piece == null) continue;
            float distance = RtmOffsetMath.distance(mx, my, piece[0][0], piece[0][1], piece[1][0], piece[1][1]);
            if (distance < bestDistance) { best = i; bestDistance = distance; }
        }
        return best;
    }

    static int hitArrow(float[] origin, float[][] axes, float mx, float my) {
        if (origin == null) return -1;
        int best = -1;
        float bestDistance = GRAB_DISTANCE;
        for (int axis = 0; axis < 3; axis++) {
            float[] tip = axes[axis];
            // 視線とほぼ平行で画面上の長さが短い軸は、動かす量が定まらないためつかめません。
            if (tip == null || Math.hypot(tip[0] - origin[0], tip[1] - origin[1]) < 8) continue;
            float distance = RtmOffsetMath.distance(mx, my, origin[0], origin[1], tip[0], tip[1]);
            if (distance <= bestDistance) { best = axis; bestDistance = distance; }
        }
        return best;
    }

    private RtmOffsetLayout() {}
}
