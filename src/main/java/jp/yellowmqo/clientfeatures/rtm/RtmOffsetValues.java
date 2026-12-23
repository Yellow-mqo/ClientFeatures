package jp.yellowmqo.clientfeatures.rtm;


/** オフセット画面の値の並びと丸め方、ドラッグや数値の入力から求める新しい値です。 */
final class RtmOffsetValues {
    /** 位置・回転・大きさとも1/64ずつ変えます(回転は1/64度)。2進数で割り切れるため、小数の桁が増えすぎません。 */
    static final float STEP = 1 / 64F, ANGLE_STEP = STEP, SCALE_MIN = 1 / 64F, SCALE_MAX = 10;

    /** 上へ60 GUI px動かすと大きさが2倍になります。 */
    static final float SCALE_DRAG = 60;

    /** 値の並びです。入力欄もこの順で扱います。 */
    static final int ROLL = 3, PITCH = 4, YAW = 5, SCALE = 6, VALUES = 7;

    static Float parse(String text) {
        try {
            float value = Float.parseFloat(text.trim());
            return Float.isNaN(value) || Float.isInfinite(value) ? null : value;
        } catch (NumberFormatException exception) { return null; }
    }

    /** 1/64単位に丸めます。表示はRTMと同じString.valueOfで、2進数で割り切れるため桁が増えすぎません。 */
    static float snap(float value) { return Math.round(value / STEP) * STEP; }

    static String format(float value) {
        float snapped = snap(value);
        return String.valueOf(snapped == 0 ? 0F : snapped);
    }

    /** 刻みを無くしたときの表示の細かさです。小数4桁で、見た目には無段階で動き、浮動小数点の誤差の桁は出しません。 */
    static final float FINE = 1.0E-4F;

    /** モデル軸では、位置と回転を刻まずに動かします。ワールド軸では1/64刻みです。位置と回転は、それぞれで選んだ軸に従います。 */
    static float moveThreshold() { return RtmOffsetHandles.worldMove ? STEP / 2 : FINE / 2; }

    static float angleThreshold() { return RtmOffsetHandles.worldTurn ? ANGLE_STEP / 2 : FINE / 2; }

    static String formatMove(float value) { return RtmOffsetHandles.worldMove ? format(value) : fine(value); }

    static String formatTurn(float value) { return RtmOffsetHandles.worldTurn ? formatAngle(value) : fine(value % 360); }

    /** 小数4桁に丸めて表示します。 */
    static String fine(float value) {
        float rounded = Math.round(value / FINE) * FINE;
        // 0.1234のような値を、2進数の誤差を含まない短い表記にします。
        return String.valueOf(rounded == 0 ? 0F : Float.parseFloat(String.format(java.util.Locale.ROOT, "%.4f", rounded)));
    }

    /** 回転は1/64度単位に丸め、RTMと同じく360度で割った余りにします。 */
    static String formatAngle(float value) {
        float snapped = (Math.round(value / ANGLE_STEP) * ANGLE_STEP) % 360;
        return String.valueOf(snapped == 0 ? 0F : snapped);
    }

    /** 大きさは1/64単位に丸め、1/64から10倍までに収めます。 */
    static String formatScale(float value) {
        return String.valueOf(Math.max(SCALE_MIN, Math.min(SCALE_MAX, snap(value))));
    }

    /** つかんだ位置から上へ動かすほど大きくします。 */
    static float scaleDrag(float start, float startY, float mouseY) {
        return start * (float) Math.pow(2, (startY - mouseY) / SCALE_DRAG);
    }

    /** 入力欄の見出しです。位置と回転は今からの変化量、大きさは開いた時点の大きさに対する倍率を入れます。 */
    static String inputLabel(int target) {
        if (target < 3) return "XYZ".charAt(target) + "方向に移動";
        if (target <= YAW) return new String[] {"Roll", "Pitch", "Yaw"}[target - ROLL] + "で回転(度)";
        return "大きさを何倍に";
    }

    /** 今の値です。モデルが無い場合(テスト)は、ハンドルの配置に使った値か入力欄、それも無ければ初期値です。 */
    static float[] currentValues(RtmOffsetState state) {
        if (state.tile != null) return RtmOffsetHandles.values(state.tile);
        if (state.shownValues != null) return state.shownValues.clone();
        float[] result = new float[VALUES];
        result[SCALE] = 1;
        if (state.fields != null) for (int i = 0; i < VALUES; i++) if (state.fields[i] != null) result[i] = parseOr(state.fields[i].getText(), result[i]);
        return result;
    }

    /**
     * 入力した数値をtargetのハンドルで操作したときの、入力欄の並び(長さVALUES)の文字列です。変えない欄はnullです。
     * 位置は矢印の向きにamountブロック、回転はリングの軸まわりにamount度動かします(ドラッグと同じ軸と向き)。大きさは右クリックした時点の大きさのamount倍にします。
     */
    static String[] inputTexts(RtmOffsetState state, int target, float amount) {
        float[] current = currentValues(state);
        String[] texts = new String[VALUES];
        if (target < 3) {
            if (state.moveAxes[target] == null) return texts;
            float[] delta = RtmOffsetMath.offsetDelta(state.offsetFrame, state.moveAxes[target], amount);
            for (int i = 0; i < 3; i++) if (Math.abs(delta[i]) >= moveThreshold()) texts[i] = formatMove(current[i] + delta[i]);
        } else if (target <= YAW) {
            RtmOffsetInput.prepareRotation(state, target, current);
            float[] next = rotationValues(state, target, (float) Math.toRadians(amount));
            for (int i = 0; i < 3; i++) if (Math.abs(next[i] - state.startValues[i]) >= angleThreshold()) texts[ROLL + i] = formatTurn(next[i]);
        } else texts[SCALE] = formatScale((state.inputScale > 0 ? state.inputScale : current[SCALE]) * amount);
        return texts;
    }

    /** 入力欄に入れてよい文字(半角の数字・小数点・マイナス)です。 */
    static boolean numeric(char character) {
        return character >= '0' && character <= '9' || character == '.' || character == '-';
    }

    /** 入れてよい文字だけを残します。カーソルの位置は、消した分だけ前へ詰めます。 */
    static String numericOnly(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) if (numeric(text.charAt(i))) result.append(text.charAt(i));
        return result.toString();
    }

    private static float parseOr(String text, float fallback) {
        Float value = parse(text);
        return value == null ? fallback : value;
    }

    /** ドラッグ中の値を、入力欄の並び(長さVALUES)の文字列で求めます。変えない欄はnullです。 */
    static String[] dragTexts(RtmOffsetState state, float mx, float my) {
        int target = state.dragging;
        String[] texts = new String[VALUES];
        if (target < 3) {
            // 途中のホイールで割合が変わるため、前回からの移動量を足していきます。
            state.dragMoved += RtmOffsetMath.arrowDelta(state.dragVector, mx - state.dragX, my - state.dragY, state.dragRate);
            state.dragX = mx; state.dragY = my;
            // 斜めの軸に沿って動かすと、X・Y・Zの値がまとめて変わります。
            float[] delta = RtmOffsetMath.offsetDelta(state.offsetFrame, state.dragAxisEye, state.dragMoved);
            for (int i = 0; i < 3; i++) {
                // 動かす前の値が刻みの倍数でなくても、つかんだだけでは値を変えません。
                if (Math.abs(delta[i]) >= moveThreshold()) texts[i] = formatMove(state.startOffsets[i] + delta[i]);
            }
        } else if (target <= YAW) {
            float radians;
            if (state.tangent != null) {
                float moved = (mx - state.startMouseX) * state.tangent[0] + (my - state.startMouseY) * state.tangent[1];
                radians = moved / state.tangentRadius;
            } else {
                float[] center = state.ringCenter;
                if (center == null) return texts;
                float angle = (float) Math.atan2(my - center[1], mx - center[0]);
                state.totalAngle += RtmOffsetMath.wrap(angle - state.lastAngle);
                state.lastAngle = angle;
                radians = state.totalAngle * state.ringOrientation[target];
            }
            state.turnRadians = radians;
            float[] next = rotationValues(state, target, radians);
            for (int i = 0; i < 3; i++) if (Math.abs(next[i] - state.startValues[i]) >= angleThreshold()) texts[ROLL + i] = formatTurn(next[i]);
        } else {
            float value = scaleDrag(state.startValue, state.startMouseY, my);
            if (Math.abs(value - state.startValue) >= STEP / 2) texts[SCALE] = formatScale(value);
        }
        return texts;
    }

    /**
     * つかんだリングの軸(モデルの今の向きでの軸か、ワールドの軸)まわりにradiansだけ回したときの、Roll・Pitch・Yawの値です。
     * 1つのリングを回しても、回転の組み合わせによっては3つの値がまとめて変わります。
     */
    static float[] rotationValues(RtmOffsetState state, int ring, float radians) {
        float[] result = state.startValues.clone();
        int index = ring - ROLL;
        if (state.dragAxis == null && (!state.rotates[0] || !state.rotates[1])) {
            // RollかPitchを使わないモデルは、つかんだリングの値だけを変えます。
            result[index] = state.startValues[index] + (float) Math.toDegrees(radians) * state.signs[index];
            return result;
        }
        // モデルの軸は今の向きの後ろから、ワールドの軸は回転の前から掛けます。
        double[][] target = state.dragAxis != null ? RtmOffsetMath.multiply(RtmOffsetMath.axisAngle(state.dragAxis, radians), state.startRotation)
            : RtmOffsetMath.multiply(state.startRotation, RtmOffsetMath.axisRotation(RtmOffsetMath.ROTATION_AXIS[ring], radians));
        double[] actual = RtmOffsetMath.decompose(target, state.lastActual, state.rotates[2]);
        state.lastActual = actual;
        for (int i = 0; i < 3; i++) {
            if (i == 2 && !state.rotates[2]) continue;
            result[i] = (float) Math.toDegrees(actual[i]) * state.signs[i];
        }
        return result;
    }

    private RtmOffsetValues() {}
}
