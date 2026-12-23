package jp.yellowmqo.clientfeatures.capes;

/**
 * 1人分のマントの揺れです。Minecraftのクラスには依存せず、プレイヤーも参照しません。
 *
 * <p>マントを、上端から下端までつながった振り子の列として計算します。状態として持つのは点の位置ではなく、
 * 等間隔の節ごとの布の向き (後ろへの角度と横への角度) だけです。位置は向きを上から足して求めるため、
 * どれだけ激しく動いても布は伸び縮みせず、長さを直す反復計算も要りません。</p>
 *
 * <p>各節に働く力は次の3つです。
 * <ul>
 * <li>重力と空気抵抗の合力: 振り子は合力の向きへ回ろうとします (トルクは合力の、布に垂直な成分)。
 *     空気抵抗は、体の速度と逆向きの風を受けるものとして速度に比例させます。</li>
 * <li>曲げの硬さ: 隣の節との角度の差を戻す力です (曲がった梁の復元力の差分近似)。上端は辺だけを体に留めるため、
 *     後ろへの角度は上端の節でも自由に変わります。横への角度は、両肩の高さが揃うよう上端では0に固定します。</li>
 * <li>減衰: 合力の強さの平方根に比例させ、重力や速度が変わっても揺れの収まり方 (減衰比) を揃えます。</li>
 * </ul>
 * 止まったときは、上端から下へ進む区切りを動かし、区切りを過ぎた節から順に体へ引き寄せます。
 * 体の動きは上の節から下の節へ1つずつ遅れて伝えます。このため、向きを変えると下の方ほど遅れて振れます。</p>
 *
 * <p>節の数は描画の分割数と別に固定しているので、分割数を変えても動きは変わりません。
 * 座標はモデルと同じ向きで、xが体の左、yが下、zが後ろです。</p>
 */
final class CapeMotion {
    /** 節の間の数です。節は上端の0から下端のLINKSまであります。 */
    static final int LINKS = 8;
    private static final int SUBSTEPS = 4;
    private static final double RADIANS = Math.PI / 180, STEP = 1.0 / SUBSTEPS;

    /** スニーク中の体の傾きです (ModelBipedのbipedBody)。 */
    static final double SNEAK = 0.5;
    /** これより遠くへ1 tickで移ったら、移動ではなくテレポートとして扱います (ブロック)。 */
    static final double TELEPORT = 20;
    /** 速度の上限です (ブロック/tick)。歩く速さではほとんど変えず、上限へ滑らかに近づけます。 */
    static final double SPEED_LIMIT = 1.2;
    /** 速度を均す割合です。標準のマントが体を追う割合と同じです。 */
    static final double SMOOTHING = 0.25;

    /** 重力の設定が100%のときの強さです。ほかの力は、この値が1のときを基準に決めています。 */
    private static final double GRAVITY = 0.75;
    /** 重力を1としたときの、速度1あたりの空気抵抗です。 */
    private static final double DRAG = 3.2;
    /** 落下中に、下から入った空気が布を体から離す力です。 */
    private static final double BILLOW = 0.9;
    /** 上の方は体の陰になるため、前進の風を弱く受けます。上端での割合です。 */
    private static final double WAKE = 0.55;
    /** 体の回転 (ラジアン/tick) と横の移動を、横の力へ換える割合です。 */
    private static final double TURN = 1.2, SIDE = 2.6;
    /** 歩行の揺れを、前後の力へ換える割合です。 */
    private static final double STRIDE = 3;
    /** 止まったとみなす速さの上限 (ブロック/tick) と、体の回転の上限 (ラジアン/tick) です。 */
    private static final double STILL_SPEED = 0.06, STILL_TURN = 0.12;
    /** 止まった後に体へ引き寄せる力と、滑らかに下ろすために加える減衰です。 */
    private static final double PULL = 1.75, HOLD = 1.5;
    /** 引き寄せがまだ届かない節を空中に残す減衰 (下りる向きだけに掛けます) です。上と下の時間の差を大きくします。 */
    private static final double FLOAT = 2;
    /** 引き寄せる範囲が1 tickに下へ進む割合と、その境目のぼかしの幅です。長さはマントの全長を1とします。 */
    private static final double DESCENT = 0.026, FADE = 0.7;
    /** 止まった直後に、境目をぼかしの幅のこの割合まで進めます。付け根がすぐに降りはじめます。 */
    private static final double START = 0.4;
    /** 止まったことに気づく速さと、止まった後に残った風を消す速さです (1 tickに近づける割合)。 */
    private static final double PACE = 0.7, CALMING = 0.6;
    /** 合力1あたりの角加速度です。振り子の周期が約14 tickになります。 */
    private static final double RESPONSE = 0.2;
    private static final double BENDING = 1.1, DAMPING = 0.5;
    /** 上の節から下の節へ、1 tickに伝わる割合です。 */
    private static final double FOLLOW = 0.85;
    /** 水中での重力・動く速さ・減衰・風の倍率です。 */
    private static final double WATER_GRAVITY = 0.35, WATER_RESPONSE = 0.35, WATER_DAMPING = 1.1, WATER_WIND = 0.3;

    /** 後ろへの角度の下限と上限、隣の節との差の上限、横への角度の上限です。 */
    static final double MIN_PITCH = -25 * RADIANS, MAX_PITCH = 125 * RADIANS, MAX_BEND = 30 * RADIANS, MAX_ROLL = 50 * RADIANS;
    /** 上端での角度の上限です。水平を超えると、布の厚みが体へ入ります。下端のMAX_PITCHまで少しずつ広げます。 */
    private static final double MAX_TOP_PITCH = 80 * RADIANS;
    /** 計算した横への角度を、見た目のねじれに使う割合です。 */
    static final double TWIST = 0.25;

    private final double phase;
    private final double[] pitch = new double[LINKS + 1], roll = new double[LINKS + 1], oldPitch = new double[LINKS + 1], oldRoll = new double[LINKS + 1];
    private final double[] pitchSpeed = new double[LINKS + 1], rollSpeed = new double[LINKS + 1];
    private final double[] back = new double[LINKS + 1], down = new double[LINKS + 1], side = new double[LINKS + 1];

    private boolean located;
    private double lastX, lastY, lastZ, lastYaw;
    private double speedX, speedY, speedZ, turn, lean, water, oldWater;
    /** calmは、止まっているときの後ろ向きの力です。体の陰の影響を受けない分として、風と分けて扱います。 */
    private double calm;
    /** 今の速さと、止まっている度合い (0-1)、引き寄せが上端から進んだ割合 (0-1) です。 */
    private double pace, still, descent;
    private double forward, oldForward, oldSpeedY, walked, oldWalked, stride, oldStride;
    private long ticks;

    /** @param seed プレイヤーごとの値です。風の揺れをずらすために使います。 */
    CapeMotion(int seed) {
        // 続き番号でも位相が散らばるよう、黄金比で割り振ります。
        double turns = seed * 0.6180339887498949;
        phase = (turns - Math.floor(turns)) * 2 * Math.PI;
        settle();
    }

    /** 静止した状態に戻します。 */
    private void settle() {
        for (int i = 0; i <= LINKS; i++) {
            pitch[i] = oldPitch[i] = roll[i] = oldRoll[i] = pitchSpeed[i] = rollSpeed[i] = 0;
            back[i] = 0; down[i] = GRAVITY; side[i] = 0;
        }
        located = false;
        speedX = speedY = speedZ = turn = lean = water = oldWater = calm = pace = 0; still = descent = 1;
        forward = oldForward = oldSpeedY = walked = oldWalked = stride = oldStride = 0;
    }

    /**
     * 1 tick進めます。
     * @param yaw 体の向き (度)
     * @param distance 歩いた距離 (distanceWalkedModified)
     * @param bob 歩行の揺れの大きさ (cameraYaw)
     */
    void tick(double x, double y, double z, double yaw, boolean sneaking, boolean inWater, double distance, double bob, CapeSettings settings) {
        System.arraycopy(pitch, 0, oldPitch, 0, pitch.length);
        System.arraycopy(roll, 0, oldRoll, 0, roll.length);
        oldWater = water; oldForward = forward; oldSpeedY = speedY; oldWalked = walked; oldStride = stride;
        ticks++;

        follow(x, y, z, yaw);
        double angle = finite(yaw) ? yaw * RADIANS : lastYaw * RADIANS, sin = Math.sin(angle), cos = Math.cos(angle);
        forward = speedZ * cos - speedX * sin;
        double left = speedX * cos + speedZ * sin;
        if (finite(distance)) walked = distance;
        stride = finite(bob) ? clamp(bob, -0.2, 0.2) : 0;
        lean += ((sneaking ? SNEAK : 0) - lean) * 0.5;
        water += ((inWater ? 1 : 0) - water) * 0.2;

        rest(settings.gravity / 100.0);
        push(left, GRAVITY * settings.gravity / 100.0 * mix(1, WATER_GRAVITY, water));
        for (int i = 0; i < SUBSTEPS; i++) swing();
        if (!healthy()) settle();
    }

    /** 体の速度と回転を測ります。標準の追従値は使わず、上限で抑えてから均します。 */
    private void follow(double x, double y, double z, double yaw) {
        if (!finite(x) || !finite(y) || !finite(z) || !finite(yaw)) { located = false; return; }
        double dx = x - lastX, dy = y - lastY, dz = z - lastZ, turned = Math.IEEEremainder(yaw - lastYaw, 360) * RADIANS;
        boolean moved = located && dx * dx + dy * dy + dz * dz <= TELEPORT * TELEPORT;
        lastX = x; lastY = y; lastZ = z; lastYaw = yaw; located = true;
        // 初めての位置とテレポートでは、位置だけを合わせて揺れは続けます。
        if (!moved) return;
        pace += (Math.min(1, Math.sqrt(dx * dx + dy * dy + dz * dz)) - pace) * PACE;
        double rate = mix(SMOOTHING, CALMING, clamp(1 - pace / STILL_SPEED, 0, 1));
        double across = limit(Math.sqrt(dx * dx + dz * dz)), rise = limit(Math.abs(dy));
        speedX += (dx * across - speedX) * rate;
        speedY += (dy * rise - speedY) * rate;
        speedZ += (dz * across - speedZ) * rate;
        turn += (clamp(turned, -0.8, 0.8) - turn) * 0.5;
    }
    /** 大きさを上限へ滑らかに近づける倍率です。 */
    private static double limit(double speed) { double ratio = speed / SPEED_LIMIT; return 1 / Math.sqrt(1 + ratio * ratio); }

    /** 止まっている間は引き寄せる範囲を下へ広げ、動き出したら早めに解きます。重力が弱いほどゆっくり進めます。 */
    private void rest(double gravity) {
        still = clamp(1 - pace / STILL_SPEED, 0, 1) * clamp(1 - Math.abs(turn) / STILL_TURN, 0, 1);
        descent = clamp(descent + DESCENT * Math.pow(gravity, 0.25) * still - 0.3 * (1 - still), 0, 1);
    }
    /** 引き寄せがその節へ届いた割合です。境目は滑らかにつなぎます。 */
    private double reach(double s) {
        double start = START * FADE * Math.min(1, descent / DESCENT);
        double ratio = clamp((start + descent * (1 + FADE * (1 - START)) - s) / FADE, 0, 1);
        return ratio * ratio * (3 - 2 * ratio);
    }

    /** 体の動きから各節の合力を求め、上から下へ遅らせて伝えます。 */
    private void push(double left, double gravity) {
        // 下の節から更新し、1 tickに1つ先の節までしか伝わらないようにします。
        for (int i = LINKS; i > 1; i--) {
            back[i] += (back[i - 1] - back[i]) * FOLLOW;
            down[i] += (down[i - 1] - down[i]) * FOLLOW;
            side[i] += (side[i - 1] - side[i]) * FOLLOW;
        }
        double backward = DRAG * forward + BILLOW * Math.max(0, -speedY), downward = gravity + DRAG * speedY;
        // 体の傾きに合わせて、力の向きを体から見た向きへ直します。
        double sin = Math.sin(lean), cos = Math.cos(lean);
        back[0] = back[1] = backward * cos - downward * sin;
        down[0] = down[1] = downward * cos + backward * sin;
        calm = -gravity * sin;
        side[1] = -SIDE * left - TURN * turn;
        for (int i = 1; i <= LINKS; i++) {
            // 後ろへ伸びた布は、体が回っても元の向きに残ろうとします。
            roll[i] -= turn * Math.sin(Math.max(0, pitch[i])) * 0.5 * i / LINKS;
        }
    }

    private void swing() {
        double response = RESPONSE * mix(1, WATER_RESPONSE, water), damping = DAMPING * Math.sqrt(mix(1, WATER_RESPONSE, water)) * mix(1, WATER_DAMPING, water);
        double bending = BENDING * response / RESPONSE;
        for (int i = 0; i <= LINKS; i++) {
            double s = (double) i / LINKS, flow = back[i] - calm;
            // 歩行の揺れは、下へ進む波として加えます。
            double b = calm + (flow > 0 ? flow * (WAKE + (1 - WAKE) * s) : flow) + STRIDE * stride * Math.sin(walked * 6 - s * 2.5) * s, d = down[i];
            double strength = Math.sqrt(b * b + d * d);
            // 両端の先には布がないため、曲げの力は片側の節からだけ受けます。
            double above = i == 0 ? pitch[0] : pitch[i - 1], below = i == LINKS ? pitch[i] : pitch[i + 1], belowRoll = i == LINKS ? roll[i] : roll[i + 1];
            double reach = reach(s), pull = PULL * still * reach;
            double resist = damping * (Math.sqrt(Math.max(strength + pull, 0.2)) + (HOLD + (pitchSpeed[i] < 0 ? FLOAT * (1 - reach) : 0)) * still);
            pitchSpeed[i] += STEP * (response * (b * Math.cos(pitch[i]) - (d + pull) * Math.sin(pitch[i]))
                + bending * (above - 2 * pitch[i] + below) - resist * pitchSpeed[i]);
            if (i == 0) continue;
            rollSpeed[i] += STEP * (response * (side[i] * Math.cos(roll[i]) - strength * Math.sin(roll[i]))
                + bending * (roll[i - 1] - 2 * roll[i] + belowRoll) - resist * rollSpeed[i]);
        }
        double depth = 0;
        for (int i = 0; i <= LINKS; i++) {
            double next = pitch[i] + pitchSpeed[i] * STEP;
            pitch[i] = clamp(next, MIN_PITCH, highest(i));
            if (i > 0) pitch[i] = clamp(pitch[i], pitch[i - 1] - MAX_BEND, pitch[i - 1] + MAX_BEND);
            // 体の背面より前へ出る節は、背面に沿う角度で止めます。
            double lowest = -Math.asin(Math.min(1, depth));
            if (pitch[i] < lowest) pitch[i] = lowest;
            if (pitch[i] != next) pitchSpeed[i] = 0;
            if (i == 0) continue;
            next = roll[i] + rollSpeed[i] * STEP;
            roll[i] = clamp(next, -MAX_ROLL, MAX_ROLL);
            if (roll[i] != next) rollSpeed[i] = 0;
            depth = Math.max(0, depth + Math.sin(pitch[i]) * Math.cos(roll[i]));
        }
    }

    /** 節ごとの、後ろへの角度の上限です。 */
    private static double highest(int i) { return mix(MAX_TOP_PITCH, MAX_PITCH, (double) i / LINKS); }

    private boolean healthy() {
        double sum = pace + descent + speedX + speedY + speedZ + turn + forward + walked;
        for (int i = 0; i <= LINKS; i++) sum += pitch[i] + roll[i] + pitchSpeed[i] + rollSpeed[i] + back[i] + down[i] + side[i];
        return finite(sum);
    }

    /** 部分tickの時点の形を求めます。揺れが無効なら1枚の板にします。 */
    void pose(float partial, CapeSettings settings, CapeShape shape) {
        double p = finite(partial) ? clamp(partial, 0, 1) : 1;
        if (!settings.sway) { shape.board(board(p)); return; }
        double wind = settings.wind / 100.0 * mix(1, WATER_WIND, mix(oldWater, water, p)) * clamp(1 / Math.sqrt(GRAVITY * settings.gravity / 100.0), 0.75, 1.4);
        double time = ticks + p;
        for (int i = 0; i <= LINKS; i++) {
            double s = (double) i / LINKS, a = mix(oldPitch[i], pitch[i], p), b = mix(oldRoll[i], roll[i], p);
            if (wind > 0 && i > 0) {
                // 周期の違う波を重ね、上から下へ進ませます。風で押される分だけ、少し後ろへ寄せます。
                double grow = wind * s * (2 - s);
                a += grow * (0.16 + 0.24 * Math.sin(4.2 * s - 0.21 * time + phase) + 0.10 * Math.sin(6.5 * s - 0.37 * time + 1.7 * phase));
                b += grow * 0.10 * Math.sin(2.6 * s - 0.13 * time + 2.3 * phase);
                a = clamp(clamp(a, MIN_PITCH, highest(i)), shape.pitch[i - 1] - MAX_BEND, shape.pitch[i - 1] + MAX_BEND);
                b = clamp(b, -MAX_ROLL, MAX_ROLL);
            }
            shape.pitch[i] = a; shape.roll[i] = b * TWIST;
        }
        shape.bend(settings.segments);
    }
    /** 板の傾きです。標準のマントの式を、均した速度で求めます (標準の追従の遅れは、均した速度の3倍です)。 */
    double board(double p) {
        double degrees = 6 + Math.max(0, mix(oldForward, forward, p)) * 150 + clamp(-30 * mix(oldSpeedY, speedY, p), -6, 32)
            + Math.sin(mix(oldWalked, walked, p) * 6) * 32 * mix(oldStride, stride, p);
        return clamp(degrees, 0, 90) * RADIANS;
    }

    private static double mix(double from, double to, double ratio) { return from + (to - from) * ratio; }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private static boolean finite(double value) { return !Double.isNaN(value) && !Double.isInfinite(value); }
}
