package jp.yellowmqo.clientfeatures.rtm;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Mouse;

/** オフセット画面のハンドルのドラッグと、数値の入力欄の操作です。 */
final class RtmOffsetInput {
    /**
     * 位置のドラッグの途中で視点の距離がbeforeからafterに変わったとき、以後の割合を合わせます。
     * それまでに動かした量は変えないため、ホイールを回してもモデルは跳びません。
     */
    static void zoomDrag(RtmOffsetState state, double before, double after) {
        if (state.dragging >= 0 && state.dragging < 3 && before > 0) state.dragRate *= (float) (after / before);
    }

    @SuppressWarnings("unchecked")
    private static boolean overControl(GuiScreen screen, float mx, float my) {
        try {
            List<GuiButton> buttons = (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n");
            for (GuiButton button : buttons) {
                if (button.visible && mx >= button.xPosition && mx < button.xPosition + button.width
                    && my >= button.yPosition && my < button.yPosition + button.height) return true;
            }
        } catch (RuntimeException ignored) {}
        RtmOffsetState state = RtmOffsetHandles.STATES.get(screen);
        if (state != null && overInput(state, mx, my)) return true;
        // 左のボタンの列と、右側の入力欄と見出しの列です。
        return mx < RtmOffsetHandles.LEFT_PANEL || mx >= screen.width - RtmOffsetHandles.RIGHT_PANEL;
    }

    static final int INPUT_WIDTH = 64, INPUT_HEIGHT = 14;

    static boolean overInput(RtmOffsetState state, float mx, float my) {
        GuiTextField input = state.input;
        // 見出しの行も含めます。
        return input != null && mx >= input.xPosition - 1 && mx < input.xPosition + input.width + 1
            && my >= input.yPosition - 12 && my < input.yPosition + input.height + 1;
    }

    /** ハンドルの近く(矢印は先端、リングはクリックした所、大きさは四角の右)に入力欄を開きます。 */
    private static void openInput(RtmOffsetState state, GuiScreen screen, int target, float mx, float my) {
        float[] anchor = target < 3 ? state.screenAxes[target] : target == RtmOffsetValues.SCALE ? state.screenOrigin : new float[] {mx, my};
        if (anchor == null) anchor = new float[] {mx, my};
        int x = Math.round(anchor[0]) + 8, y = Math.round(anchor[1]) + 4;
        // 左右の列と画面の端に重ならないようにします。
        x = Math.max(RtmOffsetHandles.LEFT_PANEL + 2, Math.min(screen.width - RtmOffsetHandles.RIGHT_PANEL - INPUT_WIDTH - 2, x));
        y = Math.max(14, Math.min(screen.height - INPUT_HEIGHT - 32, y));
        GuiTextField input = new GuiTextField(Minecraft.getMinecraft().fontRenderer, x, y, INPUT_WIDTH, INPUT_HEIGHT);
        input.setMaxStringLength(16);
        // 位置と回転は今からの変化量、大きさは開いた時点の大きさに対する倍率を入れます。
        input.setText(target == RtmOffsetValues.SCALE ? "1" : "0");
        state.inputScale = RtmOffsetValues.currentValues(state)[RtmOffsetValues.SCALE];
        input.setFocused(true);
        input.setCursorPositionEnd();
        input.setSelectionPos(0);
        // RTMの入力欄へキーが渡らないよう、フォーカスを外します。
        if (state.fields != null) for (GuiTextField field : state.fields) if (field != null) field.setFocused(false);
        state.input = input;
        state.inputTarget = target;
        state.dragging = -1;
    }

    static void closeInput(RtmOffsetState state) {
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(state.input);
        state.input = null;
        state.inputTarget = -1;
        state.inputScale = 0;
    }

    static void applyInput(RtmOffsetState state) {
        Float amount = RtmOffsetValues.parse(state.input.getText());
        int target = state.inputTarget;
        String[] texts = amount == null || state.fields == null ? null : RtmOffsetValues.inputTexts(state, target, amount);
        closeInput(state);
        if (texts == null) return;
        for (int i = 0; i < RtmOffsetValues.VALUES; i++) if (texts[i] != null) state.fields[i].setText(texts[i]);
        RtmOffsetHandles.syncPreview(state);
    }

    static void sanitizeInput(GuiTextField input) {
        String text = input.getText(), clean = RtmOffsetValues.numericOnly(text);
        if (clean.equals(text)) return;
        int cursor = RtmOffsetValues.numericOnly(text.substring(0, Math.min(text.length(), input.getCursorPosition()))).length();
        input.setText(clean);
        input.setCursorPosition(cursor);
        input.setSelectionPos(cursor);
    }

    /**
     * 案内を出している間は、ハンドル・視点の操作を受け付けません。案内を閉じたクリックで操作が始まらないよう、
     * ボタンの押下状態とホイールだけを読み捨てて覚えます。
     */
    static void ignoreMouse(RtmOffsetState state, float mx, float my) {
        state.wasDown = Mouse.isButtonDown(0);
        state.wasRight = Mouse.isButtonDown(1);
        state.hover = -1;
        Mouse.getDWheel();
        state.lastMouseX = mx; state.lastMouseY = my;
    }

    static void handleMouse(RtmOffsetState state, GuiScreen screen, float mx, float my) {
        boolean down = Mouse.isButtonDown(0), right = Mouse.isButtonDown(1);
        // 右ドラッグで、モデルの中心を回り込みます。ハンドルの上で押して動かさずに離すと、数値の入力欄を開きます。
        if (right && !state.wasRight && !state.orbiting && state.dragging < 0 && !overControl(screen, mx, my)) {
            if (state.hover >= 0) { state.rightTarget = state.hover; state.rightX = mx; state.rightY = my; }
            else state.orbiting = true;
        }
        if (right && state.rightTarget >= 0 && Math.hypot(mx - state.rightX, my - state.rightY) > 3) {
            state.rightTarget = -1;
            state.orbiting = true;
        }
        if (!right && state.rightTarget >= 0) {
            openInput(state, screen, state.rightTarget, mx, my);
            state.rightTarget = -1;
        }
        state.wasRight = right;
        if (!right) state.orbiting = false;
        if (state.orbiting) state.camera.orbit(mx - state.lastMouseX, my - state.lastMouseY);
        // ホイールで寄る・離れます。入力欄などの上では動かしません。
        int wheel = Mouse.getDWheel();
        if (wheel != 0 && !overControl(screen, mx, my)) {
            double before = state.camera.distance;
            state.camera.zoom(Integer.signum(wheel));
            zoomDrag(state, before, state.camera.distance);
        }
        state.lastMouseX = mx; state.lastMouseY = my;
        if (state.dragging < 0) {
            state.hover = state.orbiting || overControl(screen, mx, my) ? -1 : RtmOffsetLayout.hit(state, mx, my);
            if (down && !state.wasDown && state.hover >= 0) startDrag(state, state.hover, mx, my);
        } else if (!down) {
            state.dragging = -1;
        } else drag(state, mx, my);
        state.wasDown = down;
    }

    static void startDrag(RtmOffsetState state, int target, float mx, float my) {
        state.dragging = target;
        state.startMouseX = mx; state.startMouseY = my;
        float[] current = RtmOffsetValues.currentValues(state);
        state.startValue = current[target];
        if (state.fields != null && state.fields[target] != null) state.fields[target].setFocused(false);
        if (target < 3) {
            // 動かし始めた時点の矢印の画面上の向きと、モデルの距離に応じた割合を使います。矢印が奥・手前のどちらを向いていても割合は同じです。
            float[] tip = state.screenAxes[target];
            state.dragVector = RtmOffsetMath.dragDirection(state.screenOrigin, tip);
            state.startOffsets = new float[] {current[0], current[1], current[2]};
            state.dragAxisEye = state.moveAxes[target];
            state.dragRate = state.blocksPerPixel;
            state.dragMoved = 0;
            state.dragX = mx; state.dragY = my;
        } else if (target <= RtmOffsetValues.YAW) {
            float[] center = state.ringCenter;
            prepareRotation(state, target, current);
            state.turnAxisEye = state.ringWorld && state.ringAxisEye[target] != null ? state.ringAxisEye[target].clone() : null;
            state.turnRadians = 0;
            state.lastAngle = (float) Math.atan2(my - center[1], mx - center[0]);
            state.totalAngle = 0;
            state.tangent = null;
            if (state.ringOrientation[target] == 0) {
                // ほぼ真横から見ているリングは、つかんだ所の帯に沿った動きを回転量にします。
                float[][] points = state.ringPoints[target];
                int segment = Math.max(0, RtmOffsetLayout.nearestSegment(state, target, mx, my));
                float dx = points[segment + 1][0] - points[segment][0], dy = points[segment + 1][1] - points[segment][1];
                float length = (float) Math.hypot(dx, dy);
                float radius = 0;
                for (float[] point : points) if (point != null) radius = Math.max(radius, (float) Math.hypot(point[0] - center[0], point[1] - center[1]));
                if (length > 1.0E-4F && radius > 1) {
                    state.tangent = new float[] {dx / length, dy / length};
                    state.tangentRadius = radius;
                }
            }
        }
    }

    /** 回転を始める時点の値・回転行列と、ワールドの軸のリングなら回転を掛ける直前の座標系で見た軸を求めます。 */
    static void prepareRotation(RtmOffsetState state, int target, float[] current) {
        state.startValues = new float[] {current[RtmOffsetValues.ROLL], current[RtmOffsetValues.PITCH], current[RtmOffsetValues.YAW]};
        state.lastActual = new double[3];
        for (int i = 0; i < 3; i++) state.lastActual[i] = Math.toRadians(state.signs[i] * state.startValues[i]);
        state.startRotation = RtmOffsetMath.eulerRotation(state.lastActual[0], state.lastActual[1], state.lastActual[2]);
        state.dragAxis = null;
        if (state.ringWorld && state.rotationBase != null && state.ringAxisEye[target] != null) {
            // ドラッグ中に視点やリングが動いても、軸は始めた時点のままにします。
            double[][] inverse = RtmOffsetMath.inverse(RtmOffsetMath.rotationPart(state.rotationBase));
            if (inverse == null) return;
            float[] u = state.ringAxisEye[target];
            double[] local = new double[3];
            for (int row = 0; row < 3; row++) local[row] = inverse[row][0] * u[0] + inverse[row][1] * u[1] + inverse[row][2] * u[2];
            double length = Math.sqrt(local[0] * local[0] + local[1] * local[1] + local[2] * local[2]);
            if (length > 1.0E-9) state.dragAxis = new double[] {local[0] / length, local[1] / length, local[2] / length};
        }
    }

    private static void drag(RtmOffsetState state, float mx, float my) {
        String[] texts = RtmOffsetValues.dragTexts(state, mx, my);
        boolean changed = false;
        for (int i = 0; i < RtmOffsetValues.VALUES; i++) {
            if (texts[i] == null || texts[i].equals(state.fields[i].getText())) continue;
            state.fields[i].setText(texts[i]);
            changed = true;
        }
        if (changed) RtmOffsetHandles.syncPreview(state);
    }

    private RtmOffsetInput() {}
}
