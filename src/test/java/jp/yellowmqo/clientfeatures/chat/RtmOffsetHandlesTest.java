package jp.yellowmqo.clientfeatures.chat;

import org.junit.*;
import static org.junit.Assert.*;

public class RtmOffsetHandlesTest {
    @Before @After public void modelAxes() { RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = false; Settings.offsetHandlesFollowOrigin = false; }
    @Test public void movesInSixtyFourthsWithoutGrowingDecimals() {
        assertEquals(0.015625F, RtmOffsetHandles.STEP, 0);
        assertEquals("0.015625", RtmOffsetHandles.format(0.02F));
        assertEquals("0.09375", RtmOffsetHandles.format(0.1F));
        assertEquals("-1.9375", RtmOffsetHandles.format(-1.94F));
        assertEquals("0.0", RtmOffsetHandles.format(-0.007F));
        // 何度動かしても、1/64の倍数は小数6桁以内で表せます。
        float value = 0;
        for (int i = 0; i < 1000; i++) {
            value = Float.parseFloat(RtmOffsetHandles.format(value + 0.015625F * ((i % 7) - 3)));
            String text = RtmOffsetHandles.format(value);
            assertTrue(text, text.length() - text.indexOf('.') - 1 <= 6);
            assertEquals(value, Float.parseFloat(text), 0);
        }
    }

    @Test public void readsOnlyFiniteNumbers() {
        assertEquals(1.5F, RtmOffsetHandles.parse(" 1.5 "), 0);
        assertNull(RtmOffsetHandles.parse(""));
        assertNull(RtmOffsetHandles.parse("-"));
        assertNull(RtmOffsetHandles.parse("NaN"));
        assertNull(RtmOffsetHandles.parse("Infinity"));
    }

    /** 視点を原点に置き、-Z方向を見る透視投影(縦の視野角90度、縦横比2:1)と、z=-5へ平行移動したモデルビューです。 */
    private static float[] camera() {
        float[] pair = new float[32];
        float near = 0.05F, far = 100;
        pair[0] = 0.5F; pair[5] = 1;
        pair[10] = -(far + near) / (far - near); pair[11] = -1;
        pair[14] = -2 * far * near / (far - near);
        pair[16] = 1; pair[21] = 1; pair[26] = 1; pair[31] = 1;
        pair[30] = -5;
        return pair;
    }

    private static float[] toScreen(float[] pair, float x, float y, float z, int width, int height) {
        return RtmOffsetHandles.project(java.util.Arrays.copyOf(pair, 16), RtmOffsetHandles.transform(pair, 16, x, y, z, 1), width, height);
    }
    private static float handleLength(float[] pair, float[] origin, int axis) {
        return RtmOffsetHandles.handleLength(java.util.Arrays.copyOf(pair, 16), java.util.Arrays.copyOfRange(pair, 16, 32), origin, axis);
    }
    /** RTMの描画と同じく、位置・Roll・Pitch・Yaw・描画の順に記録した場合の順番です。 */
    private static final int[] ORDER = {1, 2, 3, 4, 5};
    private static RtmOffsetHandles.State update(float[] pair, int mode, float[] values) {
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        state.mode = mode;
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 4; kind++) frames[kind] = java.util.Arrays.copyOfRange(pair, 16, 32);
        RtmOffsetHandles.updateScreen(state, java.util.Arrays.copyOf(pair, 16), frames, ORDER, values, 200, 100);
        return state;
    }

    @Test public void projectsAxesToTheScreenAndConvertsDragsBackToOffsets() {
        float[] pair = camera();
        float[] origin = toScreen(pair, 0, 0, 0, 200, 100);
        assertEquals(100, origin[0], 1.0E-3); assertEquals(50, origin[1], 1.0E-3);
        float[] right = toScreen(pair, 1, 0, 0, 200, 100);
        float[] up = toScreen(pair, 0, 1, 0, 200, 100);
        // 距離5で1ブロックは、画面の高さの1/10(10 px)です。上方向は画面座標では減ります。
        assertEquals(110, right[0], 1.0E-3);
        assertEquals(40, up[1], 1.0E-3);
        float[] vector = {right[0] - origin[0], right[1] - origin[1]};
        assertEquals(1, RtmOffsetHandles.axisDelta(vector, 10, 0), 1.0E-5);
        assertEquals(0, RtmOffsetHandles.axisDelta(vector, 0, 30), 1.0E-5);
        assertEquals(0, RtmOffsetHandles.axisDelta(new float[] {0, 0}, 5, 5), 0);
        assertNull("カメラの後ろは描きません", toScreen(pair, 0, 0, 6, 200, 100));
    }

    @Test public void arrowsMoveLessPerPixelWhenTheCameraIsCloser() {
        float[] none = {0, 0, 0, 0, 0, 0, 1};
        for (float distance : new float[] {1, 5, 20}) {
            float[] pair = camera();
            pair[30] = -distance;
            RtmOffsetHandles.State state = update(pair, RtmOffsetHandles.MODE_POSITION, none);
            // 縦の視野角90度・高さ100 pxなので、距離dでは1 pxがd/50ブロックに見えます。
            assertEquals(distance / 50, state.blocksPerPixel, 1.0E-5);
            // 画面に平行な矢印は、10 px動かすとモデルも画面上で10 px動きます。
            RtmOffsetHandles.startDrag(state, 0, 100, 50);
            float moved = Float.parseFloat(RtmOffsetHandles.dragTexts(state, 110, 50)[0]);
            assertEquals(110, toScreen(pair, moved, 0, 0, 200, 100)[0], 0.02);
        }
    }

    @Test public void zoomingWhileDraggingChangesOnlyTheRest() {
        RtmOffsetHandles.State state = update(camera(), RtmOffsetHandles.MODE_POSITION, new float[] {0, 0, 0, 0, 0, 0, 1});
        RtmOffsetHandles.startDrag(state, 0, 100, 50);
        assertEquals(1, Float.parseFloat(RtmOffsetHandles.dragTexts(state, 110, 50)[0]), 1.0E-3);
        // 半分の距離まで寄っても、マウスを動かすまでは値が変わりません。
        RtmOffsetHandles.zoomDrag(state, 5, 2.5);
        assertEquals(1, Float.parseFloat(RtmOffsetHandles.dragTexts(state, 110, 50)[0]), 1.0E-3);
        assertEquals(1.5, Float.parseFloat(RtmOffsetHandles.dragTexts(state, 120, 50)[0]), 1.0E-3);
        // 位置以外のドラッグには影響しません。
        state.dragging = RtmOffsetHandles.SCALE;
        float rate = state.dragRate;
        RtmOffsetHandles.zoomDrag(state, 5, 10);
        assertEquals(rate, state.dragRate, 0);
    }

    @Test public void arrowsMoveTheSameAmountInAnyScreenDirection() {
        // 矢印の画面上の長さ(奥・手前への傾き)によらず、矢印の向きに64 px動かすと64 px分動きます。
        for (float length : new float[] {12, 120}) {
            float[] direction = RtmOffsetHandles.dragDirection(new float[] {100, 50}, new float[] {100 + length * 0.6F, 50 - length * 0.8F});
            assertEquals(1, RtmOffsetHandles.arrowDelta(direction, 64 * 0.6F, -64 * 0.8F, 1 / 64F), 1.0E-5);
            assertEquals(0, RtmOffsetHandles.arrowDelta(direction, 0.8F * 30, 0.6F * 30, 1 / 64F), 1.0E-5);
            assertEquals(-0.5F, RtmOffsetHandles.arrowDelta(direction, -32 * 0.6F, 32 * 0.8F, 1 / 64F), 1.0E-5);
        }
        assertEquals(0, RtmOffsetHandles.arrowDelta(RtmOffsetHandles.dragDirection(new float[] {1, 1}, new float[] {1, 1}), 5, 5, 1 / 64F), 0);
    }

    @Test public void handlesKeepTheSameScreenSizeAtAnyDistance() {
        float[] near = camera(), far = camera();
        far[30] = -20;
        for (float[] pair : new float[][] {near, far}) {
            float length = handleLength(pair, new float[3], 0);
            float[] origin = toScreen(pair, 0, 0, 0, 200, 100);
            float[] tip = toScreen(pair, length, 0, 0, 200, 100);
            assertEquals(100 * RtmOffsetHandles.HANDLE_SCREEN, tip[0] - origin[0], 0.05);
        }
        // オフセットの座標系が拡大されている場合は、その分だけ短くします。
        float[] scaled = camera();
        scaled[16] = 2;
        assertEquals(handleLength(near, new float[3], 0) / 2, handleLength(scaled, new float[3], 0), 1.0E-5);
    }

    @Test public void grabsTheNearestVisibleAxis() {
        float[] origin = {100, 50};
        float[][] axes = {{130, 50}, {100, 20}, {102, 52}};
        assertEquals(0, RtmOffsetHandles.hitArrow(origin, axes, 120, 53));
        assertEquals(1, RtmOffsetHandles.hitArrow(origin, axes, 98, 30));
        assertEquals(-1, RtmOffsetHandles.hitArrow(origin, axes, 140, 80));
        // 画面上で短すぎる軸(視線方向の軸)はつかみません。
        assertEquals(0, RtmOffsetHandles.hitArrow(origin, axes, 103, 51));
        axes[2] = null;
        assertEquals(-1, RtmOffsetHandles.hitArrow(null, axes, 100, 50));
        assertEquals(5, RtmOffsetHandles.distance(0, 5, -10, 0, 10, 0), 1.0E-5);
        assertEquals(5, RtmOffsetHandles.distance(13, 4, 0, 0, 10, 0), 1.0E-5);
    }

    @Test public void rotatesInSixtyFourthsOfADegreeAndScalesInSixtyFourths() {
        // 回転も位置と同じ1/64刻みです。
        assertEquals(RtmOffsetHandles.STEP, RtmOffsetHandles.ANGLE_STEP, 0);
        assertEquals("270.59375", RtmOffsetHandles.formatAngle(270.6F));
        assertEquals("10.203125", RtmOffsetHandles.formatAngle(370.2F));
        assertEquals("-90.40625", RtmOffsetHandles.formatAngle(-90.4F));
        assertEquals("-0.296875", RtmOffsetHandles.formatAngle(-0.3F));
        assertEquals("0.0", RtmOffsetHandles.formatAngle(-0.005F));
        assertEquals("1.0625", RtmOffsetHandles.formatScale(1.07F));
        assertEquals("1.078125", RtmOffsetHandles.formatScale(1.08F));
        assertEquals("0.015625", RtmOffsetHandles.formatScale(0.01F));
        assertEquals("10.0", RtmOffsetHandles.formatScale(40));
        // 上へ60 px動かすと2倍、下へ60 px動かすと半分です。
        assertEquals(2, RtmOffsetHandles.scaleDrag(1, 100, 40), 1.0E-5);
        assertEquals(0.5F, RtmOffsetHandles.scaleDrag(1, 100, 160), 1.0E-5);
        assertEquals(1, RtmOffsetHandles.scaleDrag(1, 100, 100), 0);
        assertEquals(-Math.PI / 2, RtmOffsetHandles.wrap((float) (Math.PI * 1.5)), 1.0E-5);
    }

    /** 列優先の4x4行列で、axisまわりにdegrees度回した回転です(GL11.glRotatefと同じ向き)。 */
    private static float[] rotation(int axis, float degrees) {
        float c = (float) Math.cos(Math.toRadians(degrees)), s = (float) Math.sin(Math.toRadians(degrees));
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1;
        int b = (axis + 1) % 3, d = (axis + 2) % 3;
        // b軸はc倍のb軸とs倍のd軸へ、d軸は-s倍のb軸とc倍のd軸へ移ります。
        m[b * 4 + b] = c; m[b * 4 + d] = s; m[d * 4 + b] = -s; m[d * 4 + d] = c;
        return m;
    }
    private static float[] multiply(float[] a, float[] b) {
        float[] m = new float[16];
        for (int column = 0; column < 4; column++) for (int row = 0; row < 4; row++)
            for (int k = 0; k < 4; k++) m[column * 4 + row] += a[k * 4 + row] * b[column * 4 + k];
        return m;
    }

    @Test public void detectsWhenRtmAppliesARotationWithTheOppositeSign() {
        float[] before = multiply(rotation(2, 180), rotation(0, 30));
        for (int axis = 0; axis < 3; axis++) {
            for (float value : new float[] {40, -125, 300}) {
                assertEquals(1, RtmOffsetHandles.rotationSign(before, multiply(before, rotation(axis, value)), axis, value));
                // 天井に付けた機械のYawのように、値の符号を反転して回す場合です。
                assertEquals(-1, RtmOffsetHandles.rotationSign(before, multiply(before, rotation(axis, -value)), axis, value));
            }
            // 拡大縮小を挟んでも向きは変わりません。
            float[] scaled = multiply(multiply(before, rotation(axis, 50)), new float[] {3, 0, 0, 0, 0, 3, 0, 0, 0, 0, 3, 0, 0, 0, 0, 1});
            assertEquals(1, RtmOffsetHandles.rotationSign(before, scaled, axis, 50));
            // 0度や180度、直後の座標系が無い場合は判定しません。
            assertEquals(0, RtmOffsetHandles.rotationSign(before, before, axis, 0));
            assertEquals(0, RtmOffsetHandles.rotationSign(before, multiply(before, rotation(axis, 180)), axis, 180));
            assertEquals(0, RtmOffsetHandles.rotationSign(before, null, axis, 40));
        }
    }

    @Test public void ringsFollowTheRightHandRuleAndAreSkippedWhenSeenEdgeOn() {
        float[] pair = camera();
        for (int axis = 0; axis < 3; axis++) {
            // 正の回転で、tが増える向きへ進みます。
            float[] start = RtmOffsetHandles.ringPoint(axis, 1, 0), turned = transformPoint(rotation(axis, 90), start);
            float[] quarter = RtmOffsetHandles.ringPoint(axis, 1, Math.PI / 2);
            for (int i = 0; i < 3; i++) assertEquals(quarter[i], turned[i], 1.0E-5);
        }
        float[] center = toScreen(pair, 0, 0, 0, 200, 100);
        // Z軸まわり(視線方向)のリングは正面から見え、正の回転は画面上で反時計回りです(GUI座標はyが下向き)。
        float[] a = point(pair, 2, 0), b = point(pair, 2, 0.13);
        assertEquals(-1, RtmOffsetHandles.orientation(center, a, b));
        // Y軸まわりのリングは真横から見るため、回す向きは帯に沿った動きで決めます。
        assertEquals(0, RtmOffsetHandles.orientation(center, point(pair, 1, 0.2), point(pair, 1, 0.33)));
        float[] values = {0, 0, 0, 0, 0, 0, 1};
        RtmOffsetHandles.State state = update(pair, RtmOffsetHandles.MODE_ROTATION, values);
        float[] onRoll = state.ringPoints[RtmOffsetHandles.ROLL][RtmOffsetHandles.RING_SEGMENTS / 8];
        assertEquals(RtmOffsetHandles.ROLL, RtmOffsetHandles.hit(state, onRoll[0], onRoll[1]));
        assertEquals("リングから離れた所はつかみません", -1, RtmOffsetHandles.hit(state, center[0] + 60, center[1] + 40));
        // 選んでいる種類のハンドルだけをつかめます。
        state.mode = RtmOffsetHandles.MODE_SCALE;
        assertEquals(RtmOffsetHandles.SCALE, RtmOffsetHandles.hit(state, center[0] + 2, center[1] - 2));
        assertEquals(-1, RtmOffsetHandles.hit(state, onRoll[0], onRoll[1]));
        state.mode = RtmOffsetHandles.MODE_POSITION;
        float[] arrow = state.screenAxes[0];
        assertEquals(0, RtmOffsetHandles.hit(state, (center[0] + arrow[0]) / 2, center[1]));
        assertEquals(-1, RtmOffsetHandles.hit(state, center[0] + 2, center[1] - 2 + 30));
        // 帯は回転軸の向きに幅を持ちます(Rollなら視線方向なので、正面からは線に近く見えます)。
        float[] edgeA = state.ringEdgeA[RtmOffsetHandles.ROLL][0], edgeB = state.ringEdgeB[RtmOffsetHandles.ROLL][0];
        float[] yawA = state.ringEdgeA[RtmOffsetHandles.YAW][0], yawB = state.ringEdgeB[RtmOffsetHandles.YAW][0];
        assertTrue(Math.hypot(edgeA[0] - edgeB[0], edgeA[1] - edgeB[1]) < 1);
        assertTrue("Yawの帯は上下方向に幅を持ちます", Math.abs(yawA[1] - yawB[1]) > 0.5 && Math.abs(yawA[0] - yawB[0]) < 0.01);
        // 描画で読まれない回転値にはリングを出しません。
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 3; kind++) frames[kind] = java.util.Arrays.copyOfRange(pair, 16, 32);
        RtmOffsetHandles.updateScreen(state, java.util.Arrays.copyOf(pair, 16), frames, ORDER, values, 200, 100);
        assertNull(state.ringPoints[RtmOffsetHandles.YAW]);
        assertNotNull(state.ringPoints[RtmOffsetHandles.PITCH]);
    }

    @Test public void ringsTurnTogetherAndStayPerpendicular() {
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 4; kind++) frames[kind] = rotation(1, 0);
        int[] signs = {1, 1, 1};
        float[] flat = RtmOffsetHandles.ringFrame(frames, new float[] {0, 0, 0, 0, 0, 0, 1}, signs);
        float[] tilted = RtmOffsetHandles.ringFrame(frames, new float[] {0, 0, 0, 30, 20, 50, 1}, signs);
        // 3つのリングの軸は、どの角度でも互いに直角のままです。
        for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
            float dot = tilted[a * 4] * tilted[b * 4] + tilted[a * 4 + 1] * tilted[b * 4 + 1] + tilted[a * 4 + 2] * tilted[b * 4 + 2];
            assertEquals(a == b ? 1 : 0, dot, 1.0E-5);
        }
        // Pitchだけを変えても、Rollのリング(Z軸)を含むすべてのリングが一緒に回ります。
        float[] pitched = RtmOffsetHandles.ringFrame(frames, new float[] {0, 0, 0, 0, 20, 0, 1}, signs);
        assertEquals(Math.sin(Math.toRadians(20)), Math.abs(pitched[9] - flat[9]), 1.0E-5);
        // RTMと同じZ→X→Yの順の回転です。
        float[] expected = multiply(multiply(rotation(2, 30), rotation(0, 20)), rotation(1, 50));
        for (int i = 0; i < 16; i++) assertEquals(expected[i], tilted[i], 1.0E-5);
        // 値の符号が反転するモデルでは、その分だけ逆に回します。
        float[] ceiling = RtmOffsetHandles.ringFrame(frames, new float[] {0, 0, 0, 0, 0, 50, 1}, new int[] {1, 1, -1});
        float[] reversed = rotation(1, -50);
        for (int i = 0; i < 16; i++) assertEquals(reversed[i], ceiling[i], 1.0E-5);
    }

    @Test public void splitsRotationsBackIntoRollPitchAndYaw() {
        java.util.Random random = new java.util.Random(1);
        for (int n = 0; n < 500; n++) {
            double roll = (random.nextDouble() - 0.5) * 2 * Math.PI, pitch = (random.nextDouble() - 0.5) * 3, yaw = (random.nextDouble() - 0.5) * 2 * Math.PI;
            double[][] matrix = RtmOffsetHandles.eulerRotation(roll, pitch, yaw);
            double[] previous = {roll + 0.05, pitch - 0.05, yaw + 0.05};
            double[] angles = RtmOffsetHandles.decompose(matrix, previous, true);
            // 前の値に近い方の組を選ぶため、元の角度に戻ります。
            assertEquals(roll, angles[0], 1.0E-6);
            assertEquals(pitch, angles[1], 1.0E-6);
            assertEquals(yaw, angles[2], 1.0E-6);
        }
        // 前の値から360度ずれた角度は、前の値の側に寄せます。
        double[] angles = RtmOffsetHandles.decompose(RtmOffsetHandles.eulerRotation(0, 0, Math.toRadians(170)), new double[] {0, 0, Math.toRadians(-200)}, true);
        assertEquals(Math.toRadians(-190), angles[2], 1.0E-6);
        // 真上を向く場合も、同じ回転になる有限の値を返します。
        double[][] up = RtmOffsetHandles.eulerRotation(0.3, Math.PI / 2, 0.2);
        double[] locked = RtmOffsetHandles.decompose(up, new double[] {0, 1.5, 0.2}, true);
        double[][] back = RtmOffsetHandles.eulerRotation(locked[0], locked[1], locked[2]);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) assertEquals(up[r][c], back[r][c], 1.0E-6);
    }

    @Test public void turningOneRingRotatesAboutTheModelsCurrentAxis() {
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        java.util.Arrays.fill(state.rotates, true);
        // 何も回していないモデルでYawのリングを回すと、Yawだけが変わります。
        state.startValues = new float[] {0, 0, 0};
        state.lastActual = new double[3];
        state.startRotation = RtmOffsetHandles.eulerRotation(0, 0, 0);
        float[] values = RtmOffsetHandles.rotationValues(state, RtmOffsetHandles.YAW, (float) Math.toRadians(40));
        assertArrayEquals(new float[] {0, 0, 40}, values, 1.0E-3F);
        // 傾いたモデルでは、モデルの今の軸まわりに回るよう3つの値がまとめて変わります。
        float[] start = {30, 20, 50};
        state.startValues = start.clone();
        state.lastActual = new double[] {Math.toRadians(30), Math.toRadians(20), Math.toRadians(50)};
        state.startRotation = RtmOffsetHandles.eulerRotation(state.lastActual[0], state.lastActual[1], state.lastActual[2]);
        values = RtmOffsetHandles.rotationValues(state, RtmOffsetHandles.ROLL, (float) Math.toRadians(25));
        double[][] expected = RtmOffsetHandles.multiply(state.startRotation, RtmOffsetHandles.axisRotation(2, Math.toRadians(25)));
        double[][] actual = RtmOffsetHandles.eulerRotation(Math.toRadians(values[0]), Math.toRadians(values[1]), Math.toRadians(values[2]));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) assertEquals(expected[r][c], actual[r][c], 1.0E-4);
        assertTrue(values[1] != 20 && values[2] != 50);
        // 値の符号が反転するYawでは、入力値を逆にします。
        state.signs[2] = -1;
        state.startValues = new float[] {0, 0, 0};
        state.lastActual = new double[3];
        state.startRotation = RtmOffsetHandles.eulerRotation(0, 0, 0);
        assertArrayEquals(new float[] {0, 0, -40}, RtmOffsetHandles.rotationValues(state, RtmOffsetHandles.YAW, (float) Math.toRadians(40)), 1.0E-3F);
    }

    @Test public void orbitCameraLooksAtTheModelFromTheChosenDistance() {
        double[] forward = RtmOrbitCamera.forward(0, 0);
        assertArrayEquals(new double[] {0, 0, 1}, forward, 1.0E-9);
        // 下を向くと、視線は下向きです。
        assertTrue(RtmOrbitCamera.forward(90, 45)[1] < 0);
        assertEquals(-1, RtmOrbitCamera.forward(90, 0)[0], 1.0E-9);
        double[] eye = RtmOrbitCamera.eye(10, 64, -3, 30, 40, 5);
        double dx = 10 - eye[0], dy = 64 - eye[1], dz = -3 - eye[2];
        assertEquals(5, Math.sqrt(dx * dx + dy * dy + dz * dz), 1.0E-9);
        double[] look = RtmOrbitCamera.forward(30, 40);
        assertEquals(look[0], dx / 5, 1.0E-9); assertEquals(look[1], dy / 5, 1.0E-9); assertEquals(look[2], dz / 5, 1.0E-9);
        assertEquals(RtmOrbitCamera.MIN_DISTANCE, RtmOrbitCamera.clampDistance(0.1), 0);
        assertEquals(RtmOrbitCamera.MAX_DISTANCE, RtmOrbitCamera.clampDistance(100), 0);
        // 視点座標から、カメラの位置を基準にしたワールド座標へ戻せます。
        float[] view = multiply(rotation(0, 30), rotation(1, 120));
        view[12] = 0; view[13] = 0; view[14] = -0.1F;
        float[] world = {2, -1, 4};
        float[] eyePoint = RtmOffsetHandles.transform(view, 0, world[0], world[1], world[2], 1);
        double[] back = RtmOffsetHandles.inverseAffine(view, eyePoint);
        for (int i = 0; i < 3; i++) assertEquals(world[i], back[i], 1.0E-5);
    }

    @Test public void ringsSeenEdgeOnFollowTheDragAlongTheBand() {
        float[] pair = camera();
        RtmOffsetHandles.State state = update(pair, RtmOffsetHandles.MODE_ROTATION, new float[] {0, 0, 0, 0, 0, 0, 1});
        // Yawのリングは真横から見え、画面上では横線です。
        assertEquals(0, state.ringOrientation[RtmOffsetHandles.YAW]);
        float[] point = state.ringPoints[RtmOffsetHandles.YAW][RtmOffsetHandles.RING_SEGMENTS / 4 + 3];
        RtmOffsetHandles.startDrag(state, RtmOffsetHandles.YAW, point[0], point[1]);
        assertNotNull(state.tangent);
        String text = RtmOffsetHandles.dragTexts(state, point[0] + 5, point[1])[RtmOffsetHandles.YAW];
        assertNotNull(text);
        String back = RtmOffsetHandles.dragTexts(state, point[0] - 5, point[1])[RtmOffsetHandles.YAW];
        assertEquals("逆へ動かすと逆に回ります", -Float.parseFloat(text), Float.parseFloat(back), 1);
    }
    private static float[] transformPoint(float[] m, float[] p) {
        float[] r = RtmOffsetHandles.transform(m, 0, p[0], p[1], p[2], 1);
        return new float[] {r[0], r[1], r[2]};
    }
    private static float[] point(float[] pair, int axis, double t) {
        float[] p = RtmOffsetHandles.ringPoint(axis, 1, t);
        return toScreen(pair, p[0], p[1], p[2], 200, 100);
    }

    @Test public void ringsShowOnlyTheHalfFacingTheCamera() {
        float[] pair = camera();
        RtmOffsetHandles.State state = update(pair, RtmOffsetHandles.MODE_ROTATION, new float[] {0, 0, 0, 0, 0, 0, 1});
        int yaw = RtmOffsetHandles.YAW, quarter = RtmOffsetHandles.RING_SEGMENTS / 4;
        float[] front = state.ringFront[yaw];
        // Yawのリング(水平)は、t=0がカメラ側、t=πが奥です。
        assertTrue(front[0] > 0);
        assertTrue(front[RtmOffsetHandles.RING_SEGMENTS / 2] < 0);
        assertNotNull(RtmOffsetHandles.visibleSegment(state.ringPoints[yaw], front, 0));
        assertNull("奥の区間は描かず、つかめません", RtmOffsetHandles.visibleSegment(state.ringPoints[yaw], front, RtmOffsetHandles.RING_SEGMENTS / 2));
        // 境目をまたぐ区間は、境目で切ります。
        float[][] cut = RtmOffsetHandles.visibleSegment(new float[][] {{0, 0}, {10, 0}}, new float[] {1, -3}, 0);
        assertEquals(2.5F, cut[1][0], 1.0E-5);
        assertEquals(0, cut[0][0], 0);
        // 正面から見るリング(Roll)は一周すべてを描きます。
        for (int i = 0; i < RtmOffsetHandles.RING_SEGMENTS; i++)
            assertNotNull(RtmOffsetHandles.visibleSegment(state.ringPoints[RtmOffsetHandles.ROLL], state.ringFront[RtmOffsetHandles.ROLL], i));
        assertTrue(quarter > 0);
    }

    @Test public void overlappingRingsKeepOneOnTop() {
        RtmOffsetHandles.State state = update(camera(), RtmOffsetHandles.MODE_ROTATION, new float[] {0, 0, 0, 0, 0, 0, 1});
        assertArrayEquals(new int[] {RtmOffsetHandles.ROLL, RtmOffsetHandles.PITCH, RtmOffsetHandles.YAW}, RtmOffsetHandles.ringOrder(state));
        // カーソルを合わせたリングを最後(一番上)に描きます。
        state.hover = RtmOffsetHandles.ROLL;
        assertArrayEquals(new int[] {RtmOffsetHandles.PITCH, RtmOffsetHandles.YAW, RtmOffsetHandles.ROLL}, RtmOffsetHandles.ringOrder(state));
        // 正面のRollと真横のYawが交わる所では、上に描くリングをつかみます。
        float[] crossing = state.ringPoints[RtmOffsetHandles.ROLL][0];
        assertEquals(RtmOffsetHandles.ROLL, RtmOffsetHandles.hit(state, crossing[0], crossing[1]));
        state.hover = -1;
        assertEquals(RtmOffsetHandles.YAW, RtmOffsetHandles.hit(state, crossing[0], crossing[1]));
    }

    @Test public void movesAlongWorldOrModelAxes() {
        // オフセットの座標系がY軸まわりに90度回っている(設置の向き)場合です。
        float[] offsetFrame = rotation(1, 90);
        float[] delta = RtmOffsetHandles.offsetDelta(offsetFrame, new float[] {1, 0, 0}, 2);
        // オフセットのZ軸が視点のX軸を向くため、X方向に2ブロック動かすにはオフセットのZを2にします。
        assertArrayEquals(new float[] {0, 0, 2}, delta, 1.0E-5F);
        float[] pair = camera();
        System.arraycopy(rotation(1, 90), 0, pair, 16, 12);
        float[] values = {0.5F, 0, 0, 0, 0, 0, 1};
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = true;
        RtmOffsetHandles.State world = update(pair, RtmOffsetHandles.MODE_POSITION, values);
        // カメラの行列が無いテストでは、ワールドの軸は視点の軸と同じです。
        assertArrayEquals(new float[] {1, 0, 0}, world.moveAxes[0], 1.0E-5F);
        String[] texts = RtmOffsetHandles.inputTexts(world, 0, 1);
        assertNull(texts[0]); assertNull(texts[1]);
        assertEquals("1.0", texts[2]);
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = false;
        RtmOffsetHandles.State model = update(pair, RtmOffsetHandles.MODE_POSITION, values);
        // モデルの軸は、モデルの今の向き(ここでは回転0なのでオフセットの座標系)に沿います。
        texts = RtmOffsetHandles.inputTexts(model, 0, 1);
        assertEquals("1.5", texts[0]); assertNull(texts[2]);
        // モデルをYawで回すと、モデルの軸の矢印も回ります。
        float[] turned = {0, 0, 0, 0, 0, 90, 1};
        model = update(pair, RtmOffsetHandles.MODE_POSITION, turned);
        texts = RtmOffsetHandles.inputTexts(model, 0, 1);
        assertNull(texts[0]);
        assertEquals("-1.0", texts[2]);
        // 大きさの入力は値そのものです。
        assertEquals("2.5", RtmOffsetHandles.inputTexts(model, RtmOffsetHandles.SCALE, 2.5F)[RtmOffsetHandles.SCALE]);
        // 大きさは、右クリックした時点の大きさに入れた倍率を掛けます(今が2倍なら、1.5で3倍)。
        model = update(pair, RtmOffsetHandles.MODE_SCALE, new float[] {0, 0, 0, 0, 0, 0, 2});
        model.inputScale = 2;
        assertEquals("3.0", RtmOffsetHandles.inputTexts(model, RtmOffsetHandles.SCALE, 1.5F)[RtmOffsetHandles.SCALE]);
        assertEquals("1.0", RtmOffsetHandles.inputTexts(model, RtmOffsetHandles.SCALE, 0.5F)[RtmOffsetHandles.SCALE]);
        // 開いた後に大きさが変わっても、開いた時点の大きさが基準です。
        model.shownValues[RtmOffsetHandles.SCALE] = 4;
        assertEquals("3.0", RtmOffsetHandles.inputTexts(model, RtmOffsetHandles.SCALE, 1.5F)[RtmOffsetHandles.SCALE]);
        // 範囲(1/64～10倍)を超える分は収めます。
        assertEquals("10.0", RtmOffsetHandles.inputTexts(model, RtmOffsetHandles.SCALE, 100)[RtmOffsetHandles.SCALE]);
    }

    @Test public void worldRingsStayInPlaceAndRotateAboutWorldAxes() {
        float[] pair = camera();
        float[] values = {0, 0, 0, 0, 0, 90, 1};
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = true;
        RtmOffsetHandles.State state = update(pair, RtmOffsetHandles.MODE_ROTATION, values);
        assertTrue(state.ringWorld);
        // Yawを回しても、ワールドの軸のリングは向きを変えません。
        RtmOffsetHandles.State flat = update(pair, RtmOffsetHandles.MODE_ROTATION, new float[] {0, 0, 0, 0, 0, 0, 1});
        for (int ring = RtmOffsetHandles.ROLL; ring <= RtmOffsetHandles.YAW; ring++)
            assertArrayEquals(flat.ringAxisEye[ring], state.ringAxisEye[ring], 1.0E-5F);
        // ワールドのX軸(Pitchのリング)まわりに30度回すと、今の向きの前から回転を掛けた結果になります。
        String[] texts = RtmOffsetHandles.inputTexts(state, RtmOffsetHandles.PITCH, 30);
        float[] next = new float[3];
        for (int i = 0; i < 3; i++) next[i] = texts[RtmOffsetHandles.ROLL + i] == null ? values[RtmOffsetHandles.ROLL + i] : Float.parseFloat(texts[RtmOffsetHandles.ROLL + i]);
        double[][] expected = RtmOffsetHandles.multiply(RtmOffsetHandles.axisRotation(0, Math.toRadians(30)), RtmOffsetHandles.eulerRotation(0, 0, Math.toRadians(90)));
        double[][] actual = RtmOffsetHandles.eulerRotation(Math.toRadians(next[0]), Math.toRadians(next[1]), Math.toRadians(next[2]));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) assertEquals(expected[r][c], actual[r][c], 1.0E-3);
        // モデルの軸では、今の向きの後ろから掛けます(Yaw 90度のモデルのX軸は、ワールドの-Z軸です)。
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = false;
        state = update(pair, RtmOffsetHandles.MODE_ROTATION, values);
        assertFalse(state.ringWorld);
        texts = RtmOffsetHandles.inputTexts(state, RtmOffsetHandles.PITCH, 30);
        for (int i = 0; i < 3; i++) next[i] = texts[RtmOffsetHandles.ROLL + i] == null ? values[RtmOffsetHandles.ROLL + i] : Float.parseFloat(texts[RtmOffsetHandles.ROLL + i]);
        expected = RtmOffsetHandles.multiply(RtmOffsetHandles.eulerRotation(0, 0, Math.toRadians(90)), RtmOffsetHandles.axisRotation(0, Math.toRadians(30)));
        actual = RtmOffsetHandles.eulerRotation(Math.toRadians(next[0]), Math.toRadians(next[1]), Math.toRadians(next[2]));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) assertEquals(expected[r][c], actual[r][c], 1.0E-3);
        // axisAngleは、座標軸ではaxisRotationと同じです。
        double[][] a = RtmOffsetHandles.axisAngle(new double[] {0, 0, 1}, 0.7), b = RtmOffsetHandles.axisRotation(2, 0.7);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) assertEquals(b[r][c], a[r][c], 1.0E-9);
    }

    @Test public void inputLabelsNameTheHandle() {
        assertEquals("X方向に移動", RtmOffsetHandles.inputLabel(0));
        assertEquals("Yawで回転(度)", RtmOffsetHandles.inputLabel(RtmOffsetHandles.YAW));
        assertEquals("大きさを何倍に", RtmOffsetHandles.inputLabel(RtmOffsetHandles.SCALE));
    }

    @Test public void inputAcceptsOnlyHalfWidthNumbers() {
        assertTrue(RtmOffsetHandles.numeric('7'));
        assertTrue(RtmOffsetHandles.numeric('-'));
        assertTrue(RtmOffsetHandles.numeric('.'));
        assertFalse("全角の数字は入れません", RtmOffsetHandles.numeric('\uff17'));
        assertFalse(RtmOffsetHandles.numeric('\u3002'));
        assertFalse(RtmOffsetHandles.numeric('a'));
        assertFalse(RtmOffsetHandles.numeric('e'));
        assertEquals("-1.5", RtmOffsetHandles.numericOnly("\uff11-1.5\u30d6\u30ed\u30c3\u30af e"));
    }

    @Test public void modelAxesMoveAndTurnWithoutSteps() {
        RtmOffsetHandles.State state = update(camera(), RtmOffsetHandles.MODE_POSITION, new float[] {0, 0, 0, 0, 0, 0, 1});
        // モデル軸では1/64に丸めず、小数4桁まで動きます。
        assertFalse(RtmOffsetHandles.worldMove || RtmOffsetHandles.worldTurn);
        assertEquals("0.0123", RtmOffsetHandles.inputTexts(state, 0, 0.0123F)[0]);
        assertEquals("12.3457", RtmOffsetHandles.inputTexts(state, RtmOffsetHandles.YAW, 12.34567F)[RtmOffsetHandles.YAW]);
        // 1 GUI pxの1/4のドラッグでも値が変わります。
        RtmOffsetHandles.startDrag(state, 0, 100, 50);
        String moved = RtmOffsetHandles.dragTexts(state, 100.25F, 50)[0];
        assertEquals(0.25F * state.blocksPerPixel, Float.parseFloat(moved), 1.0E-4);
        // ワールド軸では1/64刻みです。
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = true;
        state = update(camera(), RtmOffsetHandles.MODE_POSITION, new float[] {0, 0, 0, 0, 0, 0, 1});
        assertEquals("0.015625", RtmOffsetHandles.inputTexts(state, 0, 0.0123F)[0]);
        assertEquals("12.34375", RtmOffsetHandles.inputTexts(state, RtmOffsetHandles.YAW, 12.34567F)[RtmOffsetHandles.YAW]);
        assertEquals("0.0", RtmOffsetHandles.fine(-0.00001F));
        assertEquals("-10.0", RtmOffsetHandles.fine(-370 % 360));
    }

    @Test public void ringsReachTheirWidestPointOnScreen() {
        // 縦の視野角70度・16:9で、4ブロック先のモデルを斜め上から見ます。
        int width = 480, height = 270;
        float f = (float) (1 / Math.tan(Math.toRadians(35)));
        float[] pair = new float[32];
        float near = 0.05F, far = 100;
        pair[0] = f * height / width; pair[5] = f; pair[10] = -(far + near) / (far - near); pair[11] = -1; pair[14] = -2 * far * near / (far - near);
        float cy = (float) Math.cos(Math.toRadians(30)), sy = (float) Math.sin(Math.toRadians(30));
        float cp = (float) Math.cos(Math.toRadians(25)), sp = (float) Math.sin(Math.toRadians(25));
        float[] view = {cy, sp * sy, -cp * sy, 0, 0, cp, sp, 0, sy, -sp * cy, cp * cy, 0, 0, 0, -4, 1};
        System.arraycopy(view, 0, pair, 16, 16);
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 4; kind++) frames[kind] = view.clone();
        RtmOffsetHandles.updateScreen(state, java.util.Arrays.copyOf(pair, 16), frames, ORDER, new float[] {0, 0, 0, 0, 0, 0, 1}, width, height);
        int n = RtmOffsetHandles.RING_SEGMENTS;
        for (int ring = RtmOffsetHandles.ROLL; ring <= RtmOffsetHandles.YAW; ring++) {
            float[][] points = state.ringPoints[ring];
            float[] front = state.ringFront[ring], center = state.ringCenter;
            double[] d = new double[n];
            for (int i = 0; i < n; i++) d[i] = Math.hypot(points[i][0] - center[0], points[i][1] - center[1]);
            int cuts = 0;
            for (int i = 0; i < n; i++) {
                if ((front[i] >= 0) == (front[i + 1] >= 0)) continue;
                cuts++;
                // 境目は、画面上で中心から最も離れる点(膨らみの頂点)から1区間以内です。
                double cut = i + front[i] / (double) (front[i] - front[i + 1]);
                int peak = -1;
                for (int k = 0; k < n; k++) if (d[k] >= d[(k + n - 1) % n] && d[k] >= d[(k + 1) % n]
                    && Math.abs(((k - cut) % n + n + n / 2) % n - n / 2) <= 1) peak = k;
                assertTrue("リング" + ring + "の境目" + cut, peak >= 0);
            }
            assertEquals(2, cuts);
        }
    }

    @Test public void worldRingsTurnWhileDraggedAndReturnWhenReleased() {
        RtmOffsetHandles.worldMove = RtmOffsetHandles.worldTurn = true;
        float[] pair = camera(), values = {0, 0, 0, 0, 0, 0, 1};
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        state.mode = RtmOffsetHandles.MODE_ROTATION;
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 4; kind++) frames[kind] = java.util.Arrays.copyOfRange(pair, 16, 32);
        float[] projection = java.util.Arrays.copyOf(pair, 16);
        RtmOffsetHandles.updateScreen(state, projection, frames, ORDER, values, 200, 100);
        // Yaw(ワールドのY軸)のリングをつかむと、その軸を覚えます。
        float[] point = state.ringPoints[RtmOffsetHandles.YAW][0];
        RtmOffsetHandles.startDrag(state, RtmOffsetHandles.YAW, point[0], point[1]);
        assertArrayEquals(new float[] {0, 1, 0}, state.turnAxisEye, 1.0E-5F);
        // 90度回している間は、Rollのリングの軸(Z)もY軸まわりに回ってXを向きます。つかんだリングの軸は変わりません。
        state.turnRadians = (float) (Math.PI / 2);
        RtmOffsetHandles.updateScreen(state, projection, frames, ORDER, values, 200, 100);
        assertArrayEquals(new float[] {1, 0, 0}, state.ringAxisEye[RtmOffsetHandles.ROLL], 1.0E-5F);
        assertArrayEquals(new float[] {0, 1, 0}, state.ringAxisEye[RtmOffsetHandles.YAW], 1.0E-5F);
        // 手を離すと、ワールドの軸の向きに戻ります。
        state.dragging = -1;
        RtmOffsetHandles.updateScreen(state, projection, frames, ORDER, values, 200, 100);
        assertArrayEquals(new float[] {0, 0, 1}, state.ringAxisEye[RtmOffsetHandles.ROLL], 1.0E-5F);
        // ドラッグした量を、リングの回転量として覚えます。
        RtmOffsetHandles.startDrag(state, RtmOffsetHandles.YAW, point[0], point[1]);
        RtmOffsetHandles.dragTexts(state, point[0] + 10, point[1]);
        assertTrue(state.turnRadians != 0);
    }

    /** 座標系の記録で呼ばれたTESRの引数を覚えます。 */
    public static final class ProbeTile extends net.minecraft.tileentity.TileEntity {}
    public static final class ProbeRenderer extends net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer {
        double[] at;
        @Override public void renderTileEntityAt(net.minecraft.tileentity.TileEntity tile, double x, double y, double z, float partialTicks) {
            at = new double[] {x, y, z, partialTicks};
        }
    }

    @SuppressWarnings("unchecked")
    @Test public void probesCallTheRendererDirectlyAndRejectFramesAwayFromTheBlock() {
        // Angelicaがまとめて描くDispatcherを通さず、TESRを直接呼びます。距離による省略も受けません。
        ProbeRenderer renderer = new ProbeRenderer();
        net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher dispatcher = net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.instance;
        dispatcher.mapSpecialRenderers.put(ProbeTile.class, renderer);
        ProbeTile tile = new ProbeTile();
        tile.xCoord = 300; tile.yCoord = 64; tile.zCoord = -20;
        net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.staticPlayerX = 10;
        net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.staticPlayerY = 70;
        net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.staticPlayerZ = -5;
        RtmOffsetHandles.renderForProbe(tile, 0.25F);
        assertArrayEquals(new double[] {290, -6, -15, 0.25}, renderer.at, 1.0E-9);
        // モデルの位置へ移した座標系だけを使います。カメラの行列のままの座標系(原点がカメラ)は使いません。
        float[] view = camera();
        view = java.util.Arrays.copyOfRange(view, 16, 32);
        float[] moved = view.clone();
        moved[12] += 6.5F; moved[13] += -0.5F; moved[14] += 2;
        assertTrue(RtmOffsetHandles.plausibleFrame(moved, view, 6.5, 0.5, 2));
        assertFalse(RtmOffsetHandles.plausibleFrame(view, view, 6.5, 0.5, 2));
        assertFalse(RtmOffsetHandles.plausibleFrame(null, view, 0, 0, 0));
    }

    @Test public void probesWaitForTheFrameMovedToTheBlock() {
        float[] view = java.util.Arrays.copyOfRange(camera(), 16, 32);
        RtmOffsetHandles.probeView = view;
        RtmOffsetHandles.probeBlock = new double[] {6, 0.5, -3};
        try {
            float[] atBlock = view.clone();
            atBlock[12] += 6; atBlock[13] += 0; atBlock[14] += -3;
            // 碍子のように描画の前(カメラの行列のまま)に読まれた位置は記録せず、ブロックへ移した後のものを記録します。
            assertFalse(RtmOffsetHandles.acceptProbe(RtmOffsetHandles.PROBE_OFFSET, view));
            assertTrue(RtmOffsetHandles.acceptProbe(RtmOffsetHandles.PROBE_OFFSET, atBlock));
            // 回転の座標系は、オフセットを記録するまで使いません。
            assertFalse(RtmOffsetHandles.acceptProbe(RtmOffsetHandles.PROBE_ROLL, atBlock));
        } finally {
            RtmOffsetHandles.probeView = null;
            RtmOffsetHandles.probeBlock = null;
        }
    }

    @Test public void rotationSignIgnoresFramesTurnedAboutAnotherAxis() {
        float[] before = multiply(rotation(1, 25), rotation(0, -15));
        // 碍子は、Yawの後に取り付けの向き(ここではX軸まわりに90度)の回転を続けて掛けます。この座標系では向きを判定しません。
        float[] attached = multiply(multiply(before, rotation(1, 40)), rotation(0, 90));
        assertEquals(0, RtmOffsetHandles.rotationSign(before, attached, 1, 40));
        // Yaw軸まわりだけの回転なら、これまでどおり判定します。
        assertEquals(1, RtmOffsetHandles.rotationSign(before, multiply(before, rotation(1, 40)), 1, 40));
        assertEquals(-1, RtmOffsetHandles.rotationSign(before, multiply(before, rotation(1, -40)), 1, 40));
    }

    @Test public void offsetFrameIsRecoveredFromTheRollFrame() {
        float[] view = java.util.Arrays.copyOfRange(camera(), 16, 32);
        // カメラの行列そのものは、ブロックの近くでもオフセットの座標系として記録しません。
        RtmOffsetHandles.probeView = view;
        RtmOffsetHandles.probeBlock = new double[] {1.5, -1, 0.2};
        try {
            assertFalse(RtmOffsetHandles.acceptProbe(RtmOffsetHandles.PROBE_OFFSET, view.clone()));
        } finally {
            RtmOffsetHandles.probeView = null;
            RtmOffsetHandles.probeBlock = null;
        }
        // Rollの座標系 = オフセットの座標系 × 位置 × 大きさ から、オフセットの座標系を戻します。
        float[] offset = multiply(view, rotation(1, 30));
        offset[12] += 1.5F; offset[13] += -1; offset[14] += 0.2F;
        float[] values = {0.25F, -0.5F, 1, 0, 0, 0, 2};
        float[] roll = offset.clone();
        for (int row = 0; row < 3; row++) roll[12 + row] += offset[row] * 0.25F + offset[4 + row] * -0.5F + offset[8 + row];
        for (int i = 0; i < 12; i++) roll[i] *= 2;
        assertArrayEquals(offset, RtmOffsetHandles.offsetFromRoll(roll, values), 1.0E-5F);
    }

    @Test public void axisButtonsPickTheModeAndTheAxisTogether() {
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        java.util.List<net.minecraft.client.gui.GuiButton> buttons = new java.util.ArrayList<net.minecraft.client.gui.GuiButton>();
        int[] ids = {RtmOffsetHandles.BUTTON_MOVE_MODEL, RtmOffsetHandles.BUTTON_MOVE_WORLD, RtmOffsetHandles.BUTTON_TURN_MODEL, RtmOffsetHandles.BUTTON_TURN_WORLD};
        for (int i = 0; i < 4; i++) {
            buttons.add(new RtmAxisButton(ids[i], RtmOffsetHandles.BUTTON_LEFT + i % 2 * RtmOffsetHandles.AXIS_BUTTON,
                i < 2 ? RtmOffsetHandles.MOVE_ROW_Y : RtmOffsetHandles.TURN_ROW_Y, RtmOffsetHandles.AXIS_BUTTON,
                i % 2 == 0 ? RtmAxisButton.CUBE : RtmAxisButton.GLOBE));
        }
        // ワールド軸で位置、モデル軸で回転を選びます。位置と回転の軸は別々に覚えます。
        RtmOffsetHandles.selectAxis(state, RtmOffsetHandles.BUTTON_TURN_MODEL);
        RtmOffsetHandles.selectAxis(state, RtmOffsetHandles.BUTTON_MOVE_WORLD);
        assertEquals(RtmOffsetHandles.MODE_POSITION, state.mode);
        assertTrue(RtmOffsetHandles.worldMove);
        assertFalse(RtmOffsetHandles.worldTurn);
        RtmOffsetHandles.updateButtons(state, buttons);
        // 操作中のボタンだけを、標準のボタンと同じくへこませます(押せない状態の見た目)。
        boolean[] enabled = {true, false, true, true};
        for (int i = 0; i < 4; i++) assertEquals("enabled " + i, enabled[i], buttons.get(i).enabled);
        RtmOffsetHandles.selectAxis(state, RtmOffsetHandles.BUTTON_TURN_MODEL);
        RtmOffsetHandles.updateButtons(state, buttons);
        enabled = new boolean[] {true, true, false, true};
        for (int i = 0; i < 4; i++) assertEquals("enabled " + i, enabled[i], buttons.get(i).enabled);
        RtmOffsetHandles.selectAxis(state, RtmOffsetHandles.BUTTON_MOVE_WORLD);
        // 位置はワールド軸なので1/64刻み、回転はモデル軸なので刻みません。
        assertEquals("0.015625", RtmOffsetHandles.formatMove(0.0123F));
        assertEquals("12.3457", RtmOffsetHandles.formatTurn(12.34567F));
        // 2つのボタンは隙間なく並べ、左右端を他のボタン(幅64)と揃えます。高さは標準のボタンと同じ20です。
        assertEquals(RtmOffsetHandles.BUTTON_WIDTH, RtmOffsetHandles.AXIS_BUTTON * 2);
        assertEquals(buttons.get(0).xPosition + buttons.get(0).width, buttons.get(1).xPosition);
        assertEquals(RtmOffsetHandles.BUTTON_LEFT + RtmOffsetHandles.BUTTON_WIDTH, buttons.get(1).xPosition + buttons.get(1).width);
        for (net.minecraft.client.gui.GuiButton button : buttons) assertEquals(20, button.height);
        // 大きさは見出しの下に横長の絵のボタンを1つ置き、大きさを操作している間はへこませます。
        RtmAxisButton scale = new RtmAxisButton(RtmOffsetHandles.BUTTON_SCALE, RtmOffsetHandles.BUTTON_LEFT, RtmOffsetHandles.SCALE_ROW_Y,
            RtmOffsetHandles.BUTTON_WIDTH, RtmAxisButton.SCALE);
        buttons.add(scale);
        assertTrue(RtmOffsetHandles.SCALE_ROW_Y >= RtmOffsetHandles.TURN_ROW_Y + 20 + RtmOffsetHandles.LABEL_HEIGHT);
        state.mode = RtmOffsetHandles.MODE_SCALE;
        RtmOffsetHandles.updateButtons(state, buttons);
        assertFalse(scale.enabled);
        for (int i = 0; i < 4; i++) assertTrue(buttons.get(i).enabled);
    }

    @Test public void axisIconsShowJapanOnTheGlobeAndACubeOutline() {
        java.awt.image.BufferedImage globe = RtmAxisIcons.globe(96), cube = RtmAxisIcons.cube(96);
        if (System.getenv("CLIENTFEATURES_ICON_PREVIEW") != null) {
            try {
                javax.imageio.ImageIO.write(globe, "png", new java.io.File(System.getenv("CLIENTFEATURES_ICON_PREVIEW"), "globe.png"));
                javax.imageio.ImageIO.write(cube, "png", new java.io.File(System.getenv("CLIENTFEATURES_ICON_PREVIEW"), "cube.png"));
                javax.imageio.ImageIO.write(RtmAxisIcons.scale(96), "png", new java.io.File(System.getenv("CLIENTFEATURES_ICON_PREVIEW"), "scale.png"));
            } catch (java.io.IOException exception) { throw new AssertionError(exception); }
        }
        // 地球: 本州は円の中央付近に描きます。海岸線(本州の東端、東経140.9度・北緯35.7度)と円の輪郭は白い線で、角と陸の内側は透明です。
        double[] honshu = RtmAxisIcons.pixel(96, 138, 36);
        assertEquals(48, honshu[0], 12);
        assertEquals(48, honshu[1], 12);
        double[] coast = RtmAxisIcons.pixel(96, 140.9, 35.7);
        int line = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) line = Math.max(line, globe.getRGB((int) coast[0] + dx, (int) coast[1] + dy) >>> 24);
        assertTrue("海岸線 " + line, line > 100);
        assertTrue(globe.getRGB(48, (int) Math.round(48 - 96 * RtmAxisIcons.RADIUS)) >>> 24 > 200);
        assertEquals(0, globe.getRGB(1, 1) >>> 24);
        // 立方体: 外周の頂点(上)に線があり、角は透明です。奥の辺(中心から下へ)は薄く描きます。
        assertTrue(cube.getRGB(48, (int) Math.round(48 - 96 * RtmAxisIcons.CUBE_RADIUS)) >>> 24 > 200);
        assertEquals(0, cube.getRGB(2, 2) >>> 24);
        int hidden = cube.getRGB(48 - 12, 48 + 7) >>> 24;
        assertTrue("奥の辺 " + hidden, hidden > 0 && hidden < 200);
        // 大きさ: 外の四角の右上の角と、左下の小さな四角の右上の角に線があり、内側は透明です。
        java.awt.image.BufferedImage scaleIcon = RtmAxisIcons.scale(96);
        assertTrue(scaleIcon.getRGB((int) (96 * 0.88), (int) (96 * 0.12)) >>> 24 > 200);
        assertTrue(scaleIcon.getRGB((int) (96 * 0.46), (int) (96 * 0.54)) >>> 24 > 200);
        assertEquals(0, scaleIcon.getRGB(30, 30) >>> 24);
    }

    @Test public void buttonTipsAppearAfterThreeQuartersOfASecond() {
        // 見出し(アイテム名の段)と説明(説明の段)の2行です。
        assertArrayEquals(new String[] {"東西南北・上下に移動", "モデルの向きに関係なく、いつも同じ方向へ動かします"}, RtmOffsetTips.tip(RtmOffsetHandles.BUTTON_MOVE_WORLD));
        assertArrayEquals(new String[] {"モデルの向きを軸に回転", "モデルが傾くと、回す軸も一緒に傾きます"}, RtmOffsetTips.tip(RtmOffsetHandles.BUTTON_TURN_MODEL));
        assertEquals("大きさを変更", RtmOffsetTips.tip(RtmOffsetHandles.BUTTON_SCALE)[0]);
        assertNull(RtmOffsetTips.tip(RtmOffsetHandles.BUTTON_RESET));
        RtmOffsetTips tips = new RtmOffsetTips();
        assertFalse(tips.update(RtmOffsetHandles.BUTTON_SCALE, 1000));
        assertFalse(tips.update(RtmOffsetHandles.BUTTON_SCALE, 1749));
        assertTrue(tips.update(RtmOffsetHandles.BUTTON_SCALE, 1750));
        // 別のボタンへ移ると数え直します。
        assertFalse(tips.update(RtmOffsetHandles.BUTTON_MOVE_MODEL, 1800));
        assertTrue(tips.update(RtmOffsetHandles.BUTTON_MOVE_MODEL, 2550));
        assertFalse(tips.update(-1, 2600));
    }

    @SuppressWarnings("unchecked")
    @Test public void firstGuideClosesOnlyWithItsOkButton() throws Exception {
        boolean enabled = Settings.enabled, handles = Settings.offsetHandles;
        Settings.enabled = Settings.offsetHandles = true;
        java.lang.reflect.Field field = RtmOffsetHandles.class.getDeclaredField("STATES");
        field.setAccessible(true);
        java.util.Map<net.minecraft.client.gui.GuiScreen, RtmOffsetHandles.State> states =
            (java.util.Map<net.minecraft.client.gui.GuiScreen, RtmOffsetHandles.State>) field.get(null);
        net.minecraft.client.gui.GuiScreen screen = new net.minecraft.client.gui.GuiScreen();
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        state.guide = true;
        states.put(screen, state);
        try {
            assertTrue(RtmOffsetHandles.guideShowing(screen));
            // OKボタンを出す前と、OKボタンの外のクリックでは閉じず、ボタンなどにも渡しません。
            assertTrue(RtmOffsetHandles.mouseClicked(screen, 20, 30, 0));
            int[] ok = RtmOffsetTips.box(126, RtmOffsetTips.GUIDE.length)[1];
            state.guideOk = ok;
            assertTrue(RtmOffsetHandles.mouseClicked(screen, 20, 30, 0));
            assertTrue(RtmOffsetHandles.guideShowing(screen));
            // OKボタンを押すと閉じます。
            assertTrue(RtmOffsetHandles.mouseClicked(screen, ok[0] + 1, ok[1] + 1, 0));
            assertFalse(RtmOffsetHandles.guideShowing(screen));
            // 閉じた後のクリックは、これまでどおり画面へ渡します。
            assertFalse(RtmOffsetHandles.mouseClicked(screen, 20, 30, 0));
        } finally {
            states.remove(screen);
            Settings.enabled = enabled;
            Settings.offsetHandles = handles;
        }
    }

    @Test public void guideShrinksFromTheWholeScreenAndPutsItsBoxBesideTheButtons() {
        int[] light = RtmOffsetTips.highlight();
        // 絵のボタンと見出しの全体を、余白を持たせて囲みます。
        assertTrue(light[0] < RtmOffsetHandles.BUTTON_LEFT && light[2] > RtmOffsetHandles.BUTTON_LEFT + RtmOffsetHandles.BUTTON_WIDTH);
        assertTrue(light[1] < RtmOffsetHandles.MOVE_LABEL_Y && light[3] > RtmOffsetHandles.SCALE_ROW_Y + 20);
        // 画面全体から始まり、少しずつ縮んで、時間を過ぎたら目的の長方形で止まります。
        assertArrayEquals(new int[] {0, 0, 320, 240}, RtmOffsetTips.animatedHighlight(0, 320, 240));
        int[] middle = RtmOffsetTips.animatedHighlight(RtmOffsetTips.GUIDE_ANIMATION / 2, 320, 240);
        assertTrue(middle[2] < 320 && middle[2] > light[2]);
        assertArrayEquals(light, RtmOffsetTips.animatedHighlight(RtmOffsetTips.GUIDE_ANIMATION, 320, 240));
        assertArrayEquals(light, RtmOffsetTips.animatedHighlight(10000, 320, 240));
        // ボックスはハイライトの右隣で、OKボタンはその右下の内側です。最小の画面幅(320)に収まります。
        int[][] layout = RtmOffsetTips.box(126, RtmOffsetTips.GUIDE.length);
        int[] box = layout[0], ok = layout[1];
        assertTrue(box[0] > light[2]);
        assertEquals(light[1], box[1]);
        assertEquals(box[2] - RtmOffsetTips.BOX_PAD, ok[2]);
        assertEquals(box[3] - RtmOffsetTips.BOX_PAD, ok[3]);
        assertEquals(20, ok[3] - ok[1]);
        assertTrue(ok[1] >= box[1] + RtmOffsetTips.BOX_PAD + RtmOffsetTips.GUIDE.length * 10);
        assertTrue(box[2] <= 320);
    }

    @Test public void viewFollowsTheOriginOnlyWhenEnabledAndNotDragging() throws Exception {
        RtmOffsetHandles.State state = new RtmOffsetHandles.State();
        assertFalse(RtmOffsetHandles.followsOrigin(state));
        Settings.offsetHandlesFollowOrigin = true;
        assertTrue(RtmOffsetHandles.followsOrigin(state));
        // 動かしている間はそのままにし、手を離した後に移します。
        state.dragging = 0;
        assertFalse(RtmOffsetHandles.followsOrigin(state));
        // 中心は一度に移し、読み取りの誤差ほどの差では動かしません。
        java.lang.reflect.Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        RtmOrbitCamera camera = (RtmOrbitCamera) ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(RtmOrbitCamera.class);
        assertTrue(camera.follow(10.5, 64.25, -3));
        assertEquals(10.5, camera.targetX, 0);
        assertEquals(64.25, camera.targetY, 0);
        assertEquals(-3, camera.targetZ, 0);
        assertFalse(camera.follow(10.5 + 1.0E-4, 64.25, -3));
        assertEquals(10.5, camera.targetX, 0);
        // 有効の間のボタンは、押せるまま標準の押せないボタンの背景(へこみ)で描きます。
        RtmToggleButton button = new RtmToggleButton(RtmOffsetHandles.BUTTON_CENTER, 6, 100, 64, "視点を原点に");
        assertEquals(1, button.getHoverState(false));
        button.on = true;
        assertTrue(button.enabled);
        assertEquals(0, button.getHoverState(false));
        assertEquals(0, button.getHoverState(true));
    }
}
