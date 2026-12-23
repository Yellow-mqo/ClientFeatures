package jp.yellowmqo.clientfeatures.capes;

import org.junit.Test;
import static org.junit.Assert.*;

// 揺れの計算を、Minecraftを起動せずに確かめます。位置の単位はピクセル (1/16ブロック) です。
public class CapeMotionTest {
    private static final double WALK = 0.216, SPRINT = 0.28;
    private static CapeWalker walker() { return new CapeWalker(CapeWalker.with(16, 100, 0)); }

    @Test public void restsFlatAgainstTheBody() {
        double[] end = walker().still(100).end();
        assertEquals(0, end[0], 1.0E-6); assertEquals(0, end[2], 1.0E-6); assertEquals(16, end[1], 1.0E-6);
        for (int gravity : new int[] {2, 50})
            assertEquals("静止時の形は重力で変わりません", end[2], new CapeWalker(CapeWalker.with(16, gravity, 0)).still(200).end()[2], 0.05);
    }
    @Test public void fasterMovementLiftsHigher() {
        double rest = walker().end()[2], walk = walker().move(80, WALK, 0, 0).end()[2], sprint = walker().move(80, SPRINT, 0, 0).end()[2], fly = walker().move(80, 1.1, 0, 0).end()[2];
        assertTrue(rest + " " + walk + " " + sprint + " " + fly, walk > rest + 2 && sprint > walk + 0.5 && fly > sprint + 3);
    }
    @Test public void bendsInsteadOfTiltingAsABoard() {
        CapeWalker walker = walker().move(80, SPRINT, 0, 0); walker.pose();
        double[] y = walker.shape.y, z = walker.shape.z;
        double top = Math.atan2(z[1], y[1]), bottom = Math.atan2(z[16] - z[15], y[16] - y[15]);
        assertTrue(Math.toDegrees(top) + " " + Math.toDegrees(bottom), bottom - top > Math.toRadians(8));
        assertTrue("上端から傾きます: " + Math.toDegrees(top), Math.toDegrees(top) > 15);
    }
    // 体に留めるのは上端の辺だけです。すぐ下から体を離れ、止まると体に沿います。
    @Test public void onlyTheTopEdgeIsAttached() {
        for (int gravity : new int[] {2, 100}) {
            CapeWalker walker = new CapeWalker(CapeWalker.with(16, gravity, 0)).move(80, SPRINT, 0, 0); CapeShape shape = walker.pose();
            assertEquals(0, shape.x[0], 0); assertEquals(0, shape.y[0], 0); assertEquals(0, shape.z[0], 0);
            assertTrue("上の方が体に貼り付いています: " + shape.z[2], shape.z[2] > 2 * Math.sin(Math.toRadians(15)));
            assertEquals(0, walker.still(100).pose().z[1], 0.02);
        }
        CapeWalker sneak = walker(); sneak.sneaking = true;
        assertEquals("スニーク中は背中に沿います", 0, sneak.still(60).pose().z[1], 0.02);
    }
    // 横への角度は、計算した値の1/4だけを見た目に使います。
    @Test public void twistStaysSmall() {
        CapeWalker walker = walker(); double most = 0;
        for (int i = 0; i < 200; i++) {
            walker.yaw += i % 40 < 20 ? 30 : -30; walker.move(1, SPRINT, 0, i % 40 < 20 ? 0.5 : -0.5); walker.pose();
            for (double roll : walker.shape.roll) most = Math.max(most, Math.abs(roll));
        }
        assertTrue("" + Math.toDegrees(most), most > Math.toRadians(3) && most <= CapeMotion.MAX_ROLL / 4 + 1.0E-9);
    }
    @Test public void fallingLiftsAndRisingPressesDown() {
        double[] falling = walker().move(40, 0, -1.5, 0).end(), rising = walker().move(40, 0, 0.5, 0).end();
        assertTrue("落下中は下端が上がります: " + falling[1], falling[1] < 6);
        assertTrue("頭の上までは回りません: " + falling[1], falling[1] > -8 && falling[2] > 6);
        assertTrue("上昇中は体に沿います: " + rising[2], rising[2] < 1.2);
        // ジャンプ1回でも、着地の頃に少し浮きます。
        CapeWalker jump = walker(); double speed = 0.42, most = 0; double rest = jump.end()[2];
        for (int i = 0; i < 12; i++) { jump.move(1, 0, speed, 0); speed = (speed - 0.08) * 0.98; most = Math.max(most, jump.end()[2]); }
        for (int i = 0; i < 6; i++) most = Math.max(most, jump.still(1).end()[2]);
        assertTrue("ジャンプ: " + most, most > rest + 1.5);
    }
    @Test public void sidewaysAndTurningSwingOnlyTheLowerPart() {
        CapeWalker side = walker().move(8, 0, 0, WALK); side.pose();
        assertTrue("左へ動くと右へ遅れます", side.shape.x[16] < -0.3);
        assertTrue("下ほど大きく振れます", Math.abs(side.shape.x[4]) < Math.abs(side.shape.x[16]) * 0.2);
        CapeWalker turn = walker().move(60, SPRINT, 0, 0); assertEquals(0, turn.end()[0], 0.01);
        for (int i = 0; i < 6; i++) { turn.yaw += 15; turn.move(1, SPRINT, 0, 0); }
        // yawが増えると右へ回り、マントは元の後ろ (体の右) に残ります。
        assertTrue("" + turn.end()[0], turn.end()[0] < -0.5);
        turn.still(150);
        assertEquals(0, turn.end()[0], 0.02); assertEquals(0, turn.end()[2], 0.1);
    }
    @Test public void waterIsSlowerAndLighter() {
        CapeWalker air = walker().move(80, 0.12, 0, 0), water = walker(); water.water = true; water.still(40).move(150, 0.12, 0, 0);
        assertTrue("水中では同じ速さでも高くなびきます", water.end()[2] > air.end()[2] + 1);
        assertTrue("水中では戻りもゆっくりです", settling(water) > settling(air));
    }
    /** 止まってから静止の位置へ落ち着くまでのtick数です。 */
    private static int settling(CapeWalker walker) {
        int last = 0; double rest = 0;
        for (int i = 1; i <= 1000; i++) if (Math.abs(walker.still(1).end()[2] - rest) > 0.5) last = i;
        assertTrue("落ち着きません: " + last, last < 120);
        return last;
    }
    @Test public void gravityControlsHeightAndSettling() {
        double before = 99; int time = 999;
        for (int gravity : new int[] {2, 20, 50, 100}) {
            CapeWalker walker = new CapeWalker(CapeWalker.with(16, gravity, 0)).move(200, SPRINT, 0, 0);
            double height = walker.end()[2]; int ticks = settling(walker);
            assertTrue(gravity + "%: " + before + "→" + height, height < before - 0.2); assertTrue(gravity + "%: " + time + "→" + ticks, ticks < time);
            before = height; time = ticks;
        }
    }

    // 分割数を変えても、同じ動きの下端の位置は大きく変わりません。
    @Test public void segmentCountKeepsTheOverallMotion() {
        CapeWalker walker = walker(); java.util.Random random = new java.util.Random(4); double most = 0;
        for (int i = 0; i < 400; i++) {
            if (i % 25 == 0) { moveX = random.nextDouble() * 1.4 - 0.2; moveY = random.nextInt(3) == 0 ? -random.nextDouble() * 1.5 : 0; moveSide = random.nextDouble() * 0.4 - 0.2; }
            walker.yaw += random.nextInt(8) == 0 ? 40 : 0; walker.move(1, moveX, moveY, moveSide);
            walker.settings = CapeWalker.with(16, 100, 0); double[] fine = walker.end();
            for (int n = 2; n < 16; n++) {
                walker.settings = CapeWalker.with(n, 100, 0); double[] end = walker.end();
                most = Math.max(most, Math.sqrt(square(end[0] - fine[0]) + square(end[1] - fine[1]) + square(end[2] - fine[2])));
            }
        }
        assertTrue("下端の差: " + most, most < 1.6);
    }
    private double moveX, moveY, moveSide;
    private static double square(double value) { return value * value; }

    // 過去の不具合1: 高速移動で入力が0と大きな値を交互に繰り返すと、上の方がガクガク折れていました。
    @Test public void alternatingFastInputDoesNotShakeTheUpperPart() {
        CapeWalker walker = walker();
        for (int i = 0; i < 120; i++) walker.move(1, i % 2 == 0 ? 10 : 0, 0, 0);
        double[] low = new double[17], high = new double[17]; java.util.Arrays.fill(low, 99); java.util.Arrays.fill(high, -99);
        for (int i = 0; i < 40; i++) {
            walker.move(1, i % 2 == 0 ? 10 : 0, 0, 0); CapeShape shape = walker.pose();
            for (int row = 0; row <= 16; row++) { low[row] = Math.min(low[row], shape.z[row]); high[row] = Math.max(high[row], shape.z[row]); }
            for (int row = 1; row < 16; row++) assertTrue("折れ: " + row, bend(shape, row) < Math.toRadians(16));
        }
        for (int row = 1; row <= 8; row++) assertTrue("上の方のぶれ: " + row + " " + (high[row] - low[row]), high[row] - low[row] < 0.2);
        assertTrue("下端のぶれ: " + (high[16] - low[16]), high[16] - low[16] < 0.6);
    }
    private static double bend(CapeShape s, int row) {
        double[] a = {s.x[row] - s.x[row - 1], s.y[row] - s.y[row - 1], s.z[row] - s.z[row - 1]}, b = {s.x[row + 1] - s.x[row], s.y[row + 1] - s.y[row], s.z[row + 1] - s.z[row]};
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2], size = Math.sqrt((square(a[0]) + square(a[1]) + square(a[2])) * (square(b[0]) + square(b[1]) + square(b[2])));
        return Math.acos(Math.min(1, dot / size));
    }
    @Test public void constantSpeedSettles() {
        for (double speed : new double[] {0.5, 1.1, 5, 15}) {
            CapeWalker walker = walker(); walker.move(150, speed, 0.0001, 0); double[] before = walker.end(), after = walker.move(25, speed, 0.0001, 0).end();
            for (int axis = 0; axis < 3; axis++) assertEquals("速さ" + speed, before[axis], after[axis], 0.02);
            assertTrue("速すぎても頭の上へ回りません", after[1] > 2);
        }
    }
    @Test public void teleportOnlyMovesTheReference() {
        CapeWalker here = walker().move(60, SPRINT, 0, 0), there = walker().move(60, SPRINT, 0, 0);
        there.x += 5000; there.y -= 40; there.z += 300;
        for (int i = 0; i < 20; i++) {
            here.move(1, SPRINT, 0, 0); there.move(1, SPRINT, 0, 0);
            assertArrayEquals(here.end(), there.end(), 0.25);
        }
    }
    @Test public void brokenInputIsForgotten() {
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, 1.0E300}) {
            CapeWalker walker = walker().move(20, SPRINT, 0, 0);
            walker.motion.tick(bad, bad, bad, bad, false, false, bad, bad, walker.settings); check(walker.pose());
            walker.motion.tick(0, 64, 0, bad, false, false, bad, bad, walker.settings); check(walker.pose()); check(walker.pose(Double.NaN));
            walker.still(150);
            assertEquals(0, walker.end()[2], 0.1);
            walker.settings = new CapeSettings(false, 16, 100, 0); check(walker.pose());
        }
    }

    // でたらめな動きでも、体へ入らず、伸び縮みや急な折り返しをしません。
    @Test public void staysSaneUnderRandomMovement() {
        java.util.Random random = new java.util.Random(7);
        for (int gravity : new int[] {2, 20, 100}) for (int wind : new int[] {0, 100}) {
            CapeWalker walker = new CapeWalker(CapeWalker.with(16, gravity, wind));
            for (int i = 0; i < 600; i++) {
                if (i % 15 == 0) { moveX = random.nextGaussian() * 0.7; moveY = random.nextGaussian() * 0.8; moveSide = random.nextGaussian() * 0.4; walker.sneaking = random.nextInt(4) == 0; walker.water = random.nextInt(5) == 0; }
                walker.yaw += random.nextGaussian() * 20; walker.move(1, moveX, moveY, moveSide);
                for (int segments : new int[] {2, 3, 7, 16}) { walker.settings = CapeWalker.with(segments, gravity, wind); check(walker.pose(random.nextFloat())); }
            }
        }
    }
    private static void check(CapeShape shape) {
        int n = shape.segments(); double length = 0;
        for (int row = 1; row <= n; row++) length += Math.sqrt(square(shape.x[row] - shape.x[row - 1]) + square(shape.y[row] - shape.y[row - 1]) + square(shape.z[row] - shape.z[row - 1]));
        assertEquals("長さ", 16, length, 16 * 0.03);
        for (int i = 0; i < shape.vertexCount() * CapeShape.STRIDE; i++) assertFalse(Float.isNaN(shape.vertices[i]) || Float.isInfinite(shape.vertices[i]));
        for (int i = 0; i < shape.vertexCount(); i++) assertTrue("体の中: " + shape.vertices[i * 8 + 2] * 16, shape.vertices[i * 8 + 2] * 16 > -0.05);
        // 端から端まで、向きの変化は半回転に届きません (自分と重なりません)。
        for (int row = 1; row < n; row++) assertTrue("折り返し: " + Math.toDegrees(bend(shape, row)), bend(shape, row) < Math.toRadians(n == 16 ? 40 : 115));
        assertEquals(0, shape.x[0], 0); assertEquals(0, shape.y[0], 0); assertEquals(0, shape.z[0], 0);
    }

    @Test public void windWavesTravelDownwardsWithoutMovingTheTop() {
        CapeWalker calm = walker(), windy = new CapeWalker(CapeWalker.with(16, 100, 100));
        double low = 99, high = -99, before = Double.NaN;
        double[] middle = new double[200], bottom = new double[200];
        for (int i = 0; i < 200; i++) {
            calm.still(1); windy.still(1);
            assertEquals("0%は無風です", 0, calm.end()[2], 0.02);
            for (double partial = 0; partial < 1; partial += 0.25) {
                CapeShape shape = windy.pose(partial); double end = shape.z[16];
                assertTrue("上端が動いています", shape.z[1] < 0.6);
                assertFalse("フレームの間で飛んでいます: " + (end - before), Math.abs(end - before) > 0.6);
                before = end; low = Math.min(low, end); high = Math.max(high, end);
            }
            CapeShape shape = windy.pose(); middle[i] = shape.z[8] - shape.z[6]; bottom[i] = shape.z[16] - shape.z[14];
        }
        assertTrue("風100%の振れ幅: " + low + "～" + high, high - low > 3 && high < 10);
        // 真ん中の波を遅らせると、下の波に最もよく重なります。
        int best = 0; double most = -1;
        for (int lag = -14; lag <= 14; lag++) { double sum = 0; for (int i = 20; i < 180; i++) sum += (middle[i] - mean(middle)) * (bottom[i + lag] - mean(bottom)); if (sum > most) { most = sum; best = lag; } }
        assertTrue("下へ進んでいません: " + best, best > 2);
        // プレイヤーごとに位相が違い、水中では弱まります。
        CapeMotion other = new CapeMotion(2); CapeShape shape = new CapeShape(); double difference = 0;
        CapeWalker same = new CapeWalker(CapeWalker.with(16, 100, 100)); other.tick(0, 64, 0, 0, false, false, 0, 0, same.settings);
        for (int i = 0; i < 60; i++) { other.tick(0, 64, 0, 0, false, false, 0, 0, same.settings); other.pose(1, same.settings, shape); difference = Math.max(difference, Math.abs(shape.z[16] - same.still(1).end()[2])); }
        assertTrue("" + difference, difference > 1);
        CapeWalker wet = new CapeWalker(CapeWalker.with(16, 100, 100)); wet.water = true; wet.still(60); double wetLow = 99, wetHigh = -99;
        for (int i = 0; i < 200; i++) { double end = wet.still(1).end()[2]; wetLow = Math.min(wetLow, end); wetHigh = Math.max(wetHigh, end); }
        assertTrue(wetHigh - wetLow < (high - low) * 0.6);
    }
    private static double mean(double[] values) { double sum = 0; for (double value : values) sum += value; return sum / values.length; }

    @Test public void framesConnectAcrossTicks() {
        CapeWalker walker = new CapeWalker(CapeWalker.with(16, 100, 60)); walker.move(5, SPRINT, 0, 0);
        for (int i = 0; i < 30; i++) {
            double end = walker.pose(1).z[16]; walker.yaw += 10; walker.move(1, SPRINT, 0, 0.1);
            assertEquals(end, walker.pose(0).z[16], 1.0E-6);
        }
    }

    // 揺れが無効なら、分割・重力・風に関係なく1枚の板のまま、前後にだけ傾きます。
    @Test public void boardOnlyTiltsBackwards() {
        CapeSettings board = new CapeSettings(false, 16, 20, 100);
        CapeWalker walker = new CapeWalker(board); double rest = tilt(walker);
        assertEquals(6, rest, 0.01);
        double walk = tilt(walker.move(60, WALK, 0, 0)); assertTrue("" + walk, walk > 30 && walk < 45);
        walker.still(60); walker.yaw = 90; walker.move(30, 0, 0, 0.3); assertEquals(0, walker.end()[0], 0);
        for (double speed : new double[] {-3, 3}) for (double up : new double[] {-3, 0, 3}) { double tilt = tilt(new CapeWalker(board).move(60, speed, up, 0.5)); assertTrue(tilt >= 0 && tilt <= 90.001); }
        assertTrue("落下では浮きます", tilt(new CapeWalker(board).move(30, 0, -1, 0)) > 25);
        assertTrue("上昇では沿います", tilt(new CapeWalker(board).move(30, 0, 1, 0)) < 1);
        assertEquals(1, walker.pose().segments());
    }
    private static double tilt(CapeWalker walker) { double[] end = walker.end(); assertEquals(16, Math.hypot(end[1], end[2]), 1.0E-6); return Math.toDegrees(Math.atan2(end[2], end[1])); }
    // 歩きやめて減速した後、付け根は待たずに降りはじめます。
    @Test public void theTopStartsToFallAtOnce() {
        for (int gravity : new int[] {2, 100}) for (double speed : new double[] {SPRINT, 1.1}) {
            CapeWalker walker = new CapeWalker(CapeWalker.with(16, gravity, 0)).move(80, speed, 0, 0);
            for (int i = 1; i <= 4; i++) walker.move(1, speed * Math.pow(0.546, i), 0, 0);
            walker.pose(); double start = walker.shape.pitch[0]; int ticks = 0;
            while (walker.shape.pitch[0] > start * 0.8 && ticks < 99) { walker.still(1).pose(); ticks++; }
            assertTrue("重力" + gravity + "% 速さ" + speed + ": " + ticks, ticks <= (gravity == 2 ? 13 : 5));
        }
    }
    // 止まると、付け根から順に滑らかに下り、最後は全体が体に沿います。
    @Test public void stoppingLaysTheClothDownFromTheTop() {
        for (int gravity : new int[] {2, 20, 100}) for (double speed : new double[] {WALK, SPRINT, 1.1}) {
            String label = "重力" + gravity + "% 速さ" + speed;
            CapeWalker walker = new CapeWalker(CapeWalker.with(16, gravity, 0)).move(80, speed, 0, 0); walker.pose();
            double[] start = walker.shape.pitch.clone(), before = start.clone(); int[] half = new int[start.length]; double widest = 0;
            for (int tick = 1; tick <= 120; tick++) {
                walker.still(1).pose(); widest = Math.max(widest, walker.shape.pitch[8] - walker.shape.pitch[0]);
                for (int i = 0; i < start.length; i++) {
                    double angle = walker.shape.pitch[i];
                    assertTrue(label + " 急に動いています: " + Math.toDegrees(before[i] - angle), Math.abs(before[i] - angle) < Math.toRadians(12));
                    if (half[i] == 0 && angle < start[i] / 2) half[i] = tick;
                    before[i] = angle;
                }
            }
            for (int i = 1; i < half.length; i++) assertTrue(label + " " + java.util.Arrays.toString(half), half[i] >= half[i - 1]);
            assertTrue(label + " " + java.util.Arrays.toString(half), half[8] >= half[0] + 8);
            assertTrue(label + " 上と下の差: " + Math.toDegrees(widest), widest > start[8] * 0.4 && (gravity < 100 || widest < start[8] * 0.65));
            for (int row = 0; row <= 16; row++) assertEquals(label + " 体に沿っていません", 0, walker.shape.z[row], 0.05);
        }
    }
}
