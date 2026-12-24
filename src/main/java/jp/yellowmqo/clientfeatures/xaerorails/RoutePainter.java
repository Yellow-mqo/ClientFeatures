package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.*;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;

/** 路線図の線と駅の印を、画面のピクセル単位で描きます。端の1ピクセルを透明へぼかし、斜めの線の段差を目立たなくします。 */
final class RoutePainter {
    private RoutePainter() { }

    /** 地図より手前にある座標の文字を消さないよう、深度テストは変えません。 */
    static void begin() {
        GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND); blend();
        GL11.glShadeModel(GL11.GL_SMOOTH);
    }
    /** 透明な部分のある画像へ描いているかどうかです。半透明の縁で画像が透けないよう、濃さを重ねて残します。 */
    static boolean layered;
    /** 地図を回して描いている角度です。 */
    static double turn;
    static void blend() {
        if (layered) OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        else GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }
    /** 地図を回していても、名前をその点の周りで水平に描きます。levelで戻します。 */
    static void upright(double x, double y) {
        if (turn == 0) return;
        GL11.glPushMatrix(); GL11.glTranslated(x, y, 0); GL11.glRotated(-turn, 0, 0, 1); GL11.glTranslated(-x, -y, 0);
    }
    static void level() { if (turn != 0) GL11.glPopMatrix(); }
    static void end() { GL11.glShadeModel(GL11.GL_FLAT); }

    /** 画面の中心を原点に、1路線を描きます。showUnbuiltがfalseなら線路のない区間を省き、trueならdashedに応じて破線か実線で描きます。 */
    static void line(RouteLayout.Line line, double cameraX, double cameraZ, double scale, double width, double reachX, double reachZ, boolean showUnbuilt, boolean dashed) {
        double margin = width * 12;
        if ((line.maxX - cameraX) * scale < -reachX - margin || (line.minX - cameraX) * scale > reachX + margin
            || (line.maxZ - cameraZ) * scale < -reachZ - margin || (line.minZ - cameraZ) * scale > reachZ + margin) return;
        int count = line.x.length, rgb = line.route.rgb();
        // 画面で2ピクセル未満になる点は飛ばします。
        int stride = (int) Math.max(1, Math.min(RouteLayout.BLOCK, 2 / (RouteLayout.STEP * scale)));
        double[] points = new double[(count / stride + 3) * 2];
        // 端の駅の印より外は描きません。外の点は印の位置へ寄せ、重なった点は省きます。
        double cutFrom = Math.max(0, line.drawFrom), cutTo = Math.min(count - 1, line.drawTo);
        for (int start = 0; start < count - 1;) {
            int end = start + 1;
            while (end < count - 1 && (showUnbuilt && !dashed || line.built[end] == line.built[start])) end++;
            if (line.built[start] || showUnbuilt) for (int from = start; from < end;) {
                // 画面に入るまとまりだけを、続けて描きます。
                if (!visible(line, from, cameraX, cameraZ, scale, reachX + margin, reachZ + margin)) { from = (from / RouteLayout.BLOCK + 1) * RouteLayout.BLOCK; continue; }
                int to = from;
                while (to < end && visible(line, to, cameraX, cameraZ, scale, reachX + margin, reachZ + margin)) to = (to / RouteLayout.BLOCK + 1) * RouteLayout.BLOCK;
                to = Math.min(to, end);
                int used = 0;
                for (int i = from;; i = Math.min(to, (i / stride + 1) * stride)) {
                    double at = Math.max(cutFrom, Math.min(cutTo, i));
                    points[used * 2] = (value(line.x, at) - cameraX) * scale + value(line.ox, at) * width; points[used * 2 + 1] = (value(line.z, at) - cameraZ) * scale + value(line.oz, at) * width;
                    if (used == 0 || points[used * 2] != points[used * 2 - 2] || points[used * 2 + 1] != points[used * 2 - 1]) used++;
                    if (i == to) break;
                }
                if (used < 2) { from = to; continue; }
                used = straighten(points, used);
                // 破線は区間の始まりからの距離で刻み、地図を動かしても流れないようにします。
                if (dashed && !line.built[start]) dashes(points, used, (from - start) * RouteLayout.STEP * scale, width, rgb, reachX, reachZ);
                else stroke(points, used, width, rgb, reachX, reachZ);
                from = to;
            }
            start = end;
        }
    }
    private static double value(double[] values, double at) {
        int i = (int) at;
        return i >= values.length - 1 ? values[values.length - 1] : values[i] + (values[i + 1] - values[i]) * (at - i);
    }
    private static double value(float[] values, double at) {
        int i = (int) at;
        return i >= values.length - 1 ? values[values.length - 1] : values[i] + (values[i + 1] - values[i]) * (at - i);
    }
    /** ほぼ真っすぐに並ぶ途中の点を省きます。ずれは0.3ピクセル以内です。スイッチバックのように来た向きへ戻る所では、折り返す点を残します。 */
    static int straighten(double[] p, int count) {
        if (count < 3) return count;
        int used = 1, previous = 0;
        double dx = 0, dz = 0, farthest = 0;
        for (int i = 1; i < count; i++) {
            double x = p[i * 2] - p[used * 2 - 2], z = p[i * 2 + 1] - p[used * 2 - 1];
            if (previous > 0 && (Math.abs(x * dz - z * dx) > 0.3 || x * dx + z * dz < farthest - 0.3)) {
                p[used * 2] = p[previous * 2]; p[used * 2 + 1] = p[previous * 2 + 1]; used++;
                x = p[i * 2] - p[used * 2 - 2]; z = p[i * 2 + 1] - p[used * 2 - 1]; previous = 0;
            }
            if (previous == 0) { double length = Math.max(1e-9, RouteLayout.length(x, z)); dx = x / length; dz = z / length; farthest = 0; }
            farthest = Math.max(farthest, x * dx + z * dz);
            previous = i;
        }
        p[used * 2] = p[previous * 2]; p[used * 2 + 1] = p[previous * 2 + 1];
        return used + 1;
    }
    private static boolean visible(RouteLayout.Line line, int point, double cameraX, double cameraZ, double scale, double reachX, double reachZ) {
        double[] box = line.blocks[Math.min(line.blocks.length - 1, point / RouteLayout.BLOCK)];
        return (box[2] - cameraX) * scale >= -reachX && (box[0] - cameraX) * scale <= reachX && (box[3] - cameraZ) * scale >= -reachZ && (box[1] - cameraZ) * scale <= reachZ;
    }
    private static void dashes(double[] points, int count, double passed, double width, int rgb, double reachX, double reachZ) {
        double on = width * 2.5, period = width * 4;
        for (int i = 1; i < count; i++) {
            double x = points[i * 2 - 2], z = points[i * 2 - 1], dx = points[i * 2] - x, dz = points[i * 2 + 1] - z, length = RouteLayout.length(dx, dz);
            if (length < 1e-6) continue;
            // 長い直線でも、画面に入る範囲の破線だけを作ります。
            double[] range = clip(x, z, dx, dz, reachX + width * 2, reachZ + width * 2);
            if (range != null) {
                double from = passed + range[0] * length, to = passed + range[1] * length;
                for (double dash = Math.floor(from / period) * period; dash < to; dash += period) {
                    double a = Math.max(dash, passed) - passed, b = Math.min(dash + on, passed + length) - passed;
                    if (b > a) stroke(new double[] {x + dx * a / length, z + dz * a / length, x + dx * b / length, z + dz * b / length}, 2, width * 0.7, rgb, reachX, reachZ);
                }
            }
            passed += length;
        }
    }
    private static double[] clip(double x, double z, double dx, double dz, double reachX, double reachZ) {
        double from = 0, to = 1;
        double[][] axes = {{x, dx, reachX}, {z, dz, reachZ}};
        for (double[] axis : axes) {
            if (Math.abs(axis[1]) < 1e-9) { if (Math.abs(axis[0]) > axis[2]) return null; continue; }
            double a = (-axis[2] - axis[0]) / axis[1], b = (axis[2] - axis[0]) / axis[1];
            from = Math.max(from, Math.min(a, b)); to = Math.min(to, Math.max(a, b));
        }
        return from < to ? new double[] {from, to} : null;
    }
    /** 鋭く折り返す点では線を分け、前後の線をどちらもその点まで同じ太さで描きます。 */
    static void stroke(double[] p, int count, double width, int rgb, double reachX, double reachZ) {
        int from = 0;
        for (int i = 1; i < count - 1; i++) if (turns(p, i)) { strip(Arrays.copyOfRange(p, from * 2, i * 2 + 2), i - from + 1, width, rgb, reachX, reachZ); from = i; }
        strip(from == 0 ? p : Arrays.copyOfRange(p, from * 2, count * 2), count - from, width, rgb, reachX, reachZ);
    }
    /** 120度より大きく向きを変える点かどうかです。 */
    static boolean turns(double[] p, int i) {
        double ax = p[i * 2] - p[i * 2 - 2], az = p[i * 2 + 1] - p[i * 2 - 1], bx = p[i * 2 + 2] - p[i * 2], bz = p[i * 2 + 3] - p[i * 2 + 1];
        return ax * bx + az * bz < -0.5 * RouteLayout.length(ax, az) * RouteLayout.length(bx, bz);
    }
    private static void strip(double[] p, int count, double width, int rgb, double reachX, double reachZ) {
        if (count < 2) return;
        double inner = Math.max(0.25, width / 2 - 0.5), outer = width / 2 + 0.5;
        double[] nx = new double[count], nz = new double[count];
        for (int i = 0; i < count; i++) {
            int a = Math.max(0, i - 1), b = Math.min(count - 1, i + 1);
            double dx = p[b * 2] - p[a * 2], dz = p[b * 2 + 1] - p[a * 2 + 1], length = RouteLayout.length(dx, dz);
            if (length < 1e-9) { nx[i] = i == 0 ? 0 : nx[i - 1]; nz[i] = i == 0 ? 1 : nz[i - 1]; }
            else { nx[i] = -dz / length; nz[i] = dx / length; }
        }
        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 1; i < count; i++) {
            double x0 = p[i * 2 - 2], z0 = p[i * 2 - 1], x1 = p[i * 2], z1 = p[i * 2 + 1];
            if (Math.max(x0, x1) < -reachX - outer || Math.min(x0, x1) > reachX + outer || Math.max(z0, z1) < -reachZ - outer || Math.min(z0, z1) > reachZ + outer) continue;
            band(x0, z0, x1, z1, nx, nz, i, -inner, 1, inner, 1, rgb);
            band(x0, z0, x1, z1, nx, nz, i, inner, 1, outer, 0, rgb);
            band(x0, z0, x1, z1, nx, nz, i, -outer, 0, -inner, 1, rgb);
        }
        GL11.glEnd();
    }
    private static void band(double x0, double z0, double x1, double z1, double[] nx, double[] nz, int i, double a, float alphaA, double b, float alphaB, int rgb) {
        color(rgb, alphaA); GL11.glVertex2d(x0 + nx[i - 1] * a, z0 + nz[i - 1] * a);
        color(rgb, alphaB); GL11.glVertex2d(x0 + nx[i - 1] * b, z0 + nz[i - 1] * b);
        GL11.glVertex2d(x1 + nx[i] * b, z1 + nz[i] * b);
        color(rgb, alphaA); GL11.glVertex2d(x1 + nx[i] * a, z1 + nz[i] * a);
    }
    /** 描く色の濃さです。編集中に、ほかの路線を薄く描くために使います。 */
    static float opacity = 1;
    static void color(int rgb, float alpha) { GL11.glColor4f((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, alpha * opacity); }

    /** 2点を結ぶ、両端の丸い形を塗ります。2点が同じなら円になります。 */
    static void capsule(double x0, double z0, double x1, double z1, double radius, int rgb) {
        double angle = RouteLayout.length(x1 - x0, z1 - z0) < 1e-6 ? 0 : Math.atan2(z1 - z0, x1 - x0);
        int half = Math.max(5, Math.min(24, (int) radius + 3));
        double[][] rim = new double[half * 2 + 2][];
        for (int i = 0; i < rim.length; i++) {
            boolean end = i <= half;
            double a = angle - Math.PI / 2 + Math.PI * (end ? i : i - 1) / half;
            rim[i] = new double[] {end ? x1 : x0, end ? z1 : z0, Math.cos(a), Math.sin(a)};
        }
        double inner = Math.max(0, radius - 0.5), outer = radius + 0.5;
        color(rgb, 1);
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        GL11.glVertex2d((x0 + x1) / 2, (z0 + z1) / 2);
        for (int i = 0; i <= rim.length; i++) { double[] r = rim[i % rim.length]; GL11.glVertex2d(r[0] + r[2] * inner, r[1] + r[3] * inner); }
        GL11.glEnd();
        GL11.glBegin(GL11.GL_QUAD_STRIP);
        for (int i = 0; i <= rim.length; i++) {
            double[] r = rim[i % rim.length];
            color(rgb, 1); GL11.glVertex2d(r[0] + r[2] * inner, r[1] + r[3] * inner);
            color(rgb, 0); GL11.glVertex2d(r[0] + r[2] * outer, r[1] + r[3] * outer);
        }
        GL11.glEnd();
    }
    /** 縁をなめらかにした、ひし形を塗ります。radiusは中心から角までの長さです。 */
    static void diamond(double x, double z, double radius, int rgb) {
        if (radius <= 0) return;
        double inner = Math.max(0, radius - 0.7), outer = radius + 0.7;
        int[][] corners = {{0, -1}, {-1, 0}, {0, 1}, {1, 0}};
        color(rgb, 1);
        GL11.glBegin(GL11.GL_QUADS);
        for (int[] each : corners) GL11.glVertex2d(x + each[0] * inner, z + each[1] * inner);
        GL11.glEnd();
        GL11.glBegin(GL11.GL_QUAD_STRIP);
        for (int i = 0; i <= 4; i++) {
            int[] each = corners[i % 4];
            color(rgb, 1); GL11.glVertex2d(x + each[0] * inner, z + each[1] * inner);
            color(rgb, 0); GL11.glVertex2d(x + each[0] * outer, z + each[1] * outer);
        }
        GL11.glEnd();
    }
    static void box(double x, double z, double width, double height, int rgb, float alpha) {
        color(rgb, alpha);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2d(x, z); GL11.glVertex2d(x, z + height); GL11.glVertex2d(x + width, z + height); GL11.glVertex2d(x + width, z);
        GL11.glEnd();
    }
    /** 縮小しすぎて線と駅の印が地図を埋めないよう、細くする度合いです。0.06倍から始め、0.0075倍で1になります。 */
    static double far(double scale) { return Math.max(0, Math.min(1, Math.log(0.06 / scale) / Math.log(2) / 3)); }

    /** 画面での駅の印です。線の幅より離れた乗り場は別の印にし、細い線でつなぎます。 */
    static final class Mark {
        /** 近い乗り場をまとめた印の両端(x0, z0, x1, z1)です。先頭は、乗り入れる路線が一番多い印です。 */
        final List<double[]> platforms = new ArrayList<double[]>();
        final List<double[]> links = new ArrayList<double[]>();
        double x() { return (platforms.get(0)[0] + platforms.get(0)[2]) / 2; }
        double z() { return (platforms.get(0)[1] + platforms.get(0)[3]) / 2; }
        /** 先頭の印の、中心から両端までの横と縦の長さです。 */
        double halfX() { return Math.abs(platforms.get(0)[2] - platforms.get(0)[0]) / 2; }
        double halfY() { return Math.abs(platforms.get(0)[3] - platforms.get(0)[1]) / 2; }
        double size() { return RouteLayout.length(platforms.get(0)[2] - platforms.get(0)[0], platforms.get(0)[3] - platforms.get(0)[1]); }
        double distance(double x, double z) {
            double best = Double.MAX_VALUE;
            for (List<double[]> list : Arrays.asList(platforms, links)) for (double[] each : list) {
                double dx = each[2] - each[0], dz = each[3] - each[1], square = dx * dx + dz * dz;
                double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - each[0]) * dx + (z - each[1]) * dz) / square));
                best = Math.min(best, RouteLayout.length(x - each[0] - dx * t, z - each[1] - dz * t));
            }
            return best;
        }
        boolean visible(double reachX, double reachZ) {
            for (List<double[]> list : Arrays.asList(platforms, links)) for (double[] each : list)
                if (Math.max(each[0], each[2]) >= -reachX && Math.min(each[0], each[2]) <= reachX && Math.max(each[1], each[3]) >= -reachZ && Math.min(each[1], each[3]) <= reachZ) return true;
            return false;
        }
    }
    /** 実際の距離がこれ以内の乗り場は、拡大しても1つの細長い印にします(ブロック)。 */
    static final double JOIN = 250;
    static Mark mark(RouteLayout.Station station, double cameraX, double cameraZ, double scale, double width) {
        Mark result = new Mark();
        int count = station.lines.size();
        double[][] p = new double[count][];
        int[] group = new int[count];
        for (int i = 0; i < count; i++) {
            p[i] = new double[] {(station.x(i) - cameraX) * scale + station.ox(i) * width, (station.z(i) - cameraZ) * scale + station.oz(i) * width};
            group[i] = i;
        }
        for (int i = 0; i < count; i++) for (int j = 0; j < i; j++) if (group[i] != group[j] && (RouteLayout.length(station.x(i) - station.x(j), station.z(i) - station.z(j)) <= JOIN
            || RouteLayout.length(p[i][0] - p[j][0], p[i][1] - p[j][1]) <= width * 1.6 + 1)) {
            int from = group[i], to = group[j];
            for (int k = 0; k < count; k++) if (group[k] == from) group[k] = to;
        }
        int most = 0;
        List<double[]> branches = new ArrayList<double[]>();
        Set<Integer> groups = new LinkedHashSet<Integer>();
        for (int each : group) groups.add(each);
        for (int each : groups) {
            double[] span = null;
            double best = -1;
            int size = 0;
            for (int i = 0; i < count; i++) if (group[i] == each) {
                size++;
                for (int j = i; j < count; j++) if (group[j] == each) {
                    double distance = RouteLayout.length(p[i][0] - p[j][0], p[i][1] - p[j][1]);
                    if (distance > best) { best = distance; span = new double[] {p[i][0], p[i][1], p[j][0], p[j][1]}; }
                }
            }
            // 両端を結ぶ直線から外れた乗り場へは、同じ太さの枝を伸ばします。近い乗り場から順に足し、並んだ枝を作りません。
            List<double[]> shape = new ArrayList<double[]>();
            shape.add(span);
            boolean[] reached = new boolean[count];
            for (int turn = 0; turn < size; turn++) {
                double nearest = Double.MAX_VALUE, x = 0, z = 0;
                int next = -1;
                for (int i = 0; i < count; i++) if (group[i] == each && !reached[i]) for (double[] part : shape) {
                    double dx = part[2] - part[0], dz = part[3] - part[1], square = dx * dx + dz * dz;
                    double t = square == 0 ? 0 : Math.max(0, Math.min(1, ((p[i][0] - part[0]) * dx + (p[i][1] - part[1]) * dz) / square)), atX = part[0] + dx * t, atZ = part[1] + dz * t;
                    double distance = RouteLayout.length(p[i][0] - atX, p[i][1] - atZ);
                    if (distance < nearest) { nearest = distance; next = i; x = atX; z = atZ; }
                }
                reached[next] = true;
                if (nearest > width * 0.8) { double[] branch = {x, z, p[next][0], p[next][1]}; shape.add(branch); branches.add(branch); }
            }
            if (size > most) { most = size; result.platforms.add(0, span); } else result.platforms.add(span);
        }
        result.platforms.addAll(branches);
        // まだつないでいない印のうち、一番近いものから順につなぎます。
        int joined = group[0];
        for (int remaining = groups.size(); remaining > 1; remaining--) {
            double best = Double.MAX_VALUE;
            int from = -1, to = -1;
            for (int i = 0; i < count; i++) if (group[i] == joined) for (int j = 0; j < count; j++) if (group[j] != joined) {
                double distance = RouteLayout.length(p[i][0] - p[j][0], p[i][1] - p[j][1]);
                if (distance < best) { best = distance; from = i; to = j; }
            }
            result.links.add(new double[] {p[from][0], p[from][1], p[to][0], p[to][1]});
            int next = group[to];
            for (int k = 0; k < count; k++) if (group[k] == next) group[k] = joined;
        }
        return result;
    }
    /** 黒い形をすべて描いてから白い形を重ね、印とつなぐ線を続いた1つの形に見せます。 */
    static void station(Mark mark, double radius, double edge) {
        for (int pass = 0; pass < 2; pass++) {
            double inset = pass == 0 ? 0 : edge;
            int rgb = pass == 0 ? 0x303030 : 0xFFFFFF;
            for (double[] each : mark.links) capsule(each[0], each[1], each[2], each[3], Math.max(0.5, radius * 0.62 - inset), rgb);
            for (double[] each : mark.platforms) capsule(each[0], each[1], each[2], each[3], Math.max(0.5, radius - inset), rgb);
        }
    }

}
